#define _GNU_SOURCE
#include <dirent.h>
#include <errno.h>
#include <fcntl.h>
#include <poll.h>
#include <signal.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ioctl.h>
#include <sys/prctl.h>
#include <sys/wait.h>
#include <termios.h>
#include <unistd.h>

static volatile sig_atomic_t stopping;
static void stop(int sig) { (void)sig; stopping = 1; }

static _Noreturn void fail(const char *what) {
    perror(what);
    _exit(126);
}

static void nonblock(int fd) {
    int flags = fcntl(fd, F_GETFL);
    if (flags < 0 || fcntl(fd, F_SETFL, flags | O_NONBLOCK) < 0) fail("nonblock");
}

// Interactive bash puts jobs in separate groups; killing only -shell misses them.
// As subreaper, only signal direct children (their PIDs cannot be reused until reaped).
static void kill_adopted(void) {
    DIR *proc = opendir("/proc");
    if (!proc) return;
    struct dirent *entry;
    while ((entry = readdir(proc))) {
        char *end;
        long pid = strtol(entry->d_name, &end, 10);
        if (*end || pid <= 1) continue;
        char path[64], statbuf[1024];
        snprintf(path, sizeof(path), "/proc/%ld/stat", pid);
        int fd = open(path, O_RDONLY | O_CLOEXEC);
        if (fd < 0) continue;
        ssize_t n = read(fd, statbuf, sizeof(statbuf) - 1);
        close(fd);
        if (n <= 0) continue;
        statbuf[n] = 0;
        char *after_comm = strrchr(statbuf, ')');
        int parent;
        if (after_comm && sscanf(after_comm + 1, " %*c %d", &parent) == 1 && parent == getpid())
            kill((pid_t)pid, SIGKILL);
    }
    closedir(proc);
}

static unsigned be16(const uint8_t *p) { return ((unsigned)p[0] << 8) | p[1]; }

int main(int argc, char **argv) {
    if (argc != 2 || argv[1][0] != '/') return 2;
    sigset_t empty;
    sigemptyset(&empty);
    sigprocmask(SIG_SETMASK, &empty, NULL);
    signal(SIGCHLD, SIG_DFL);
    signal(SIGPIPE, SIG_IGN);
    signal(SIGTERM, stop);
    if (prctl(PR_SET_CHILD_SUBREAPER, 1, 0, 0, 0) < 0) fail("subreaper");
    int master = open("/dev/ptmx", O_RDWR | O_NOCTTY | O_CLOEXEC | O_NONBLOCK);
    unsigned num;
    int unlock = 0;
    if (master < 0 || ioctl(master, TIOCSPTLCK, &unlock) < 0 || ioctl(master, TIOCGPTN, &num) < 0)
        fail("open PTY");
    char path[64];
    snprintf(path, sizeof(path), "/dev/pts/%u", num);
    int slave = open(path, O_RDWR | O_NOCTTY | O_CLOEXEC);
    struct winsize ws = {.ws_row = 24, .ws_col = 80};
    if (slave < 0 || ioctl(slave, TIOCSWINSZ, &ws) < 0) fail("open PTY slave");
    nonblock(0);
    nonblock(1);
    pid_t shell = fork();
    if (shell < 0) fail("fork");
    if (!shell) {
        close(master);
        if (setsid() < 0 || ioctl(slave, TIOCSCTTY, 0) < 0 || tcsetpgrp(slave, getpid()) < 0)
            fail("controlling tty");
        for (int i = 0; i < 3; ++i) if (dup2(slave, i) < 0) fail("dup2");
        close(slave);
        const int reset[] = {SIGPIPE, SIGHUP, SIGINT, SIGQUIT, SIGTERM, SIGTSTP, SIGTTIN, SIGTTOU};
        for (unsigned i = 0; i < sizeof(reset)/sizeof(*reset); ++i) signal(reset[i], SIG_DFL);
        execl(argv[1], "bash", "--noprofile", "--norc", "--noediting", "-i", (char *)NULL);
        fail("exec packaged bash");
    }
    close(slave);

    // Frames: D|R, big-endian u16 size, payload. R carries u16 columns, rows.
    // Keep at most one frame and one output block in flight; always watch pipe HUP.
    uint8_t frame[3 + 4096], out[8192];
    size_t have = 0, need = 3, sent = 3, off = 0, len = 0;
    int drained = 0, status = 0, protocol_error = 0;
    while (!stopping) {
        siginfo_t si = {0};
        if (waitid(P_PID, shell, &si, WEXITED | WNOHANG | WNOWAIT) < 0) break;
        int exited = si.si_pid != 0;
        int ready = have == need && need > 3;
        // stderr is a separate pipe: closing its read end cancels even a stalled data writer.
        struct pollfd p[] = {{0, ready ? 0 : POLLIN, 0},
            {master, (len ? 0 : POLLIN) | (ready ? POLLOUT : 0), 0},
            {1, len ? POLLOUT : 0, 0}, {2, 0, 0}};
        // Do not spin on a hung-up master while flushing the last block to stdout.
        if (len && !ready) p[1].fd = -1;
        int rc = poll(p, 4, exited && !len ? 0 : 150);
        if (rc < 0 && errno == EINTR) continue;
        if (rc < 0 || (exited && !len && (!rc || drained >= 8))) break;
        if ((p[0].revents | p[2].revents | p[3].revents) & (POLLERR | POLLHUP | POLLNVAL)) break;
        if (p[2].revents & POLLOUT) {
            ssize_t n = write(1, out + off, len);
            if (n > 0) { off += n; len -= n; }
            else if (errno != EINTR && errno != EAGAIN) break;
        }
        if (!len && p[1].revents & (POLLIN | POLLHUP | POLLERR)) {
            ssize_t n = read(master, out, sizeof(out));
            if (n > 0) { off = 0; len = n; drained += exited; }
            else if (!n || (errno != EAGAIN && errno != EINTR)) break;
        }
        if (p[0].revents & POLLIN) {
            ssize_t n = read(0, frame + have, need - have);
            if (n > 0) have += n;
            else if (!n || (errno != EAGAIN && errno != EINTR)) break;
            if (have == 3 && need == 3) {
                need += be16(frame + 1);
                if (need <= 3 || need > sizeof(frame) ||
                    !(frame[0] == 'D' || (frame[0] == 'R' && need == 7))) { protocol_error = 1; break; }
            }
            if (have == need && frame[0] == 'R') {
                ws.ws_col = be16(frame + 3); ws.ws_row = be16(frame + 5);
                if (!ws.ws_col || !ws.ws_row || ioctl(master, TIOCSWINSZ, &ws) < 0) { protocol_error = 1; break; }
                have = 0; need = 3;
            }
        }
        if (ready && p[1].revents & POLLOUT) {
            ssize_t n = write(master, frame + sent, need - sent);
            if (n > 0) sent += n;
            else if (errno != EINTR && errno != EAGAIN) break;
            if (sent == need) { have = 0; need = sent = 3; }
        }
    }
    // shell PID is pinned by WNOWAIT. Kill its current foreground job before tty hangup.
    pid_t fg = tcgetpgrp(master);
    if (fg > 1 && getsid(fg) == shell) kill(-fg, SIGKILL);
    kill(-shell, SIGKILL);
    kill(shell, SIGKILL);
    close(master);
    while (waitpid(shell, &status, 0) < 0 && errno == EINTR) {}
    for (int i = 0; i < 100; ++i) {
        pid_t pid;
        do { pid = waitpid(-1, NULL, WNOHANG); } while (pid > 0 || (pid < 0 && errno == EINTR));
        if (pid < 0) break;
        kill_adopted();
        usleep(20000);
    }
    return protocol_error ? 2 : WIFEXITED(status) ? WEXITSTATUS(status) : 128 + WTERMSIG(status);
}
