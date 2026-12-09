#define _GNU_SOURCE
#include <errno.h>
#include <fcntl.h>
#include <signal.h>
#include <stdlib.h>
#include <sys/file.h>
#include <sys/prctl.h>
#include <sys/wait.h>
#include <time.h>
#include <unistd.h>

static volatile sig_atomic_t stopping;

static void stop(int sig) {
    (void)sig;
    stopping = 1;
}

int main(int argc, char **argv) {
    if (argc < 4) return 125;
    char *end;
    long parent = strtol(argv[1], &end, 10);
    if (end == argv[1] || *end || parent <= 1) return 125;
    struct sigaction action = { .sa_handler = stop };
    sigemptyset(&action.sa_mask);
    if (sigaction(SIGTERM, &action, NULL) || prctl(PR_SET_PDEATHSIG, SIGTERM) || getppid() != parent)
        return 125;
    int lock = open(argv[2], O_CREAT | O_RDWR | O_CLOEXEC | O_NOFOLLOW, 0600);
    if (lock == -1) return 125;
    if (flock(lock, LOCK_EX | LOCK_NB)) return errno == EWOULDBLOCK ? 73 : 125;

    struct timespec start, now;
    if (clock_gettime(CLOCK_MONOTONIC, &start) || stopping) return 125;
    pid_t child = fork();
    if (child < 0) return 125;
    if (!child) {
        const char *shim = getenv("DSH_PROVISION_EXEC");
        if (setpgid(0, 0) || signal(SIGTERM, SIG_DFL) == SIG_ERR ||
            (shim && setenv("LD_PRELOAD", shim, 1))) _exit(125);
        unsetenv("DSH_PROVISION_EXEC");
        execv(argv[3], argv + 3);
        _exit(126);
    }
    // Establish the worker group even if Stop arrives immediately after fork.
    if (setpgid(child, child) && errno != EACCES && errno != ESRCH) {
        kill(child, SIGKILL);
        while (waitpid(child, NULL, 0) < 0 && errno == EINTR) {}
        return 125;
    }
    int result = 125;
    for (;;) {
        if (clock_gettime(CLOCK_MONOTONIC, &now)) stopping = 1;
        if (stopping || now.tv_sec - start.tv_sec >= 900) {
            result = stopping ? 143 : 124;
            kill(-child, SIGTERM);
            struct timespec grace = { .tv_sec = 3 };
            while (nanosleep(&grace, &grace) && errno == EINTR) {}
            break;
        }
        siginfo_t info = {0};
        if (waitid(P_PID, child, &info, WEXITED | WNOHANG | WNOWAIT)) {
            if (errno == EINTR) continue;
            if (errno == ECHILD) return 125;
            break;
        }
        if (info.si_pid == child) {
            result = info.si_code == CLD_EXITED ? info.si_status : 128 + info.si_status;
            break;
        }
        nanosleep(&(struct timespec){ .tv_nsec = 100000000 }, NULL);
    }
    // The unreaped worker PID prevents reuse of this process-group ID.
    kill(-child, SIGKILL);
    while (waitpid(child, NULL, 0) < 0 && errno == EINTR) {}
    return result;
}
