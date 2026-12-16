"""On-device v17 Files smoke. Invoke as the normal Termux user after confirmation."""
from contextlib import ExitStack
import os
from pathlib import Path
import secrets
import shlex
import signal
import subprocess
import sys


def android(*args):
    # Root is needed for the non-exported activity and external UI driver, not fixture IO.
    return subprocess.run(['su', '-c', shlex.join(args)], stdin=subprocess.DEVNULL,
                          stdout=subprocess.PIPE, stderr=subprocess.DEVNULL,
                          check=True, timeout=120).stdout.splitlines()


def run():
    if sys.argv[1:] != ['--parent-confirmed-v17']:
        sys.exit('STOP parent confirmation required')
    home = Path('/data/data/com.termux/files/home')
    if os.getuid() == 0 or home.stat().st_uid != os.getuid() or not home.samefile(Path.home()):
        sys.exit('STOP run as the ordinary Termux user')
    jar = Path(__file__).resolve().parents[1] / 'build/v17-files.jar'
    if not jar.is_file():
        sys.exit('STOP build the UI driver first')
    if b'package:com.dshtermux versionCode:17' not in android(
            'pm', 'list', 'packages', '--show-versioncode', 'com.dshtermux'):
        sys.exit('STOP installed target is not v17')
    leaf = '000-v17-' + secrets.token_hex(8)
    marker = 'marker-' + secrets.token_hex(8) + '.txt'

    def probe(method):
        result = android('uiautomator', 'runtest', str(jar), '-c', 'smoke.FilesSmoke#' + method,
                         '-e', 'leaf', leaf, '-e', 'marker', marker)
        if b'OK (1 test)' not in [line.strip() for line in result]:
            sys.exit('FAIL ' + method)

    def stop(signum, frame):
        raise KeyboardInterrupt

    for sig in (signal.SIGHUP, signal.SIGTERM):
        signal.signal(sig, stop)

    def remove_owned(parent, name, opened, remove):
        if not os.path.samestat(os.fstat(opened), os.stat(name, dir_fd=parent, follow_symlinks=False)):
            sys.exit('FAIL fixture replaced; refusing cleanup by name')
        remove(name, dir_fd=parent)

    # Pin workspace ancestors; never list the root or remove anything recursively.
    with ExitStack() as cleanup:
        flags = os.O_DIRECTORY | os.O_NOFOLLOW | os.O_RDONLY
        fd = os.open(home, flags)
        cleanup.callback(os.close, fd)
        for part in ('.local', 'share', 'dsh-geek', 'root', 'workspace'):
            fd = os.open(part, flags, dir_fd=fd)
            cleanup.callback(os.close, fd)
        os.mkdir(leaf, 0o700, dir_fd=fd)
        folder = os.open(leaf, flags, dir_fd=fd)
        cleanup.callback(os.close, folder)
        cleanup.callback(remove_owned, fd, leaf, folder, os.rmdir)

        launch = android('am', 'start', '-W', '-a', 'dev.dshgeek.probe.OPEN_BIONIC_WORKSPACE',
                         '-n', 'com.dshtermux/dev.dshgeek.probe.DemoActivity')
        if b'Status: ok' not in launch:
            sys.exit('FAIL activity launch')
        probe('testEnter')
        file = os.open(marker, os.O_CREAT | os.O_EXCL | os.O_WRONLY, 0o600, dir_fd=folder)
        cleanup.callback(os.close, file)
        cleanup.callback(remove_owned, folder, marker, file, os.unlink)
        probe('testRefresh')
    print('PASS v17 Termux Files: navigate, refresh, names only, fixture removed')


if __name__ == '__main__':
    try:
        run()
    except (OSError, subprocess.SubprocessError, KeyboardInterrupt):
        sys.exit('FAIL runner, device command, or fixture cleanup')
