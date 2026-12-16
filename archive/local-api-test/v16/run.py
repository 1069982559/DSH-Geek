"""Run only after explicit parent confirmation. Do not relay raw am output."""
import os
from pathlib import Path
import subprocess
import sys
import uuid


def run():
    if sys.argv[1:] != ['--parent-confirmed-v16'] or os.getuid() == 0:
        sys.exit('STOP requires parent confirmation and ordinary Termux UID')
    packages = subprocess.run(['su', '-c', 'pm list packages --show-versioncode com.dshtermux'],
                              capture_output=True, timeout=20, check=True).stdout.splitlines()
    if b'package:com.dshtermux versionCode:16' not in packages:
        sys.exit('STOP target is not installed v16')
    root = Path('/data/data/com.termux/files/home/.local/share/dsh-geek/root/workspace')
    leaf = 'v16-chat-' + uuid.uuid4().hex
    fixture = root / leaf
    # Do not create the parent; a missing helper-created parent must fail on the host.
    if root.resolve() != root or os.path.lexists(fixture):
        sys.exit('STOP unsafe workspace path')
    command = f'am instrument -w -r -e fixture {leaf} com.dshtermux.v16test/.ChatProbe'
    try:
        proc = subprocess.run(['su', '-c', command], stdin=subprocess.DEVNULL,
                              capture_output=True, timeout=240)
    except subprocess.TimeoutExpired:
        sys.exit('FAIL timeout; engine, session and workspace cleanup unconfirmed')
    lines = set(proc.stdout.splitlines())

    def field(key, value):
        return f'INSTRUMENTATION_RESULT: {key}={value}'.encode() in lines

    checks = ('target', 'engine', 'login', 'workspace', 'create', 'read_only', 'list', 'archive', 'endpoint_closed')
    complete = True
    for key in checks:
        if field(key, 'PASS'):
            print('PASS', key)
        else:
            complete = False
        if field('failure', key) or field('cleanup_failure', key):
            print('FAIL', key)
    if field('cleanup_failure', 'stop'):
        print('FAIL stop')
    if field('session_residue', 'ARCHIVED'):
        print('NOTE archived blank session record retained')
    elif field('session_residue', 'POSSIBLE') or not lines or b'INSTRUMENTATION_CODE: -1' not in lines:
        print('NOTE session residue not ruled out')
    if field('workspace', 'PASS') and root.resolve() == root:
        try:
            fixture.rmdir()  # Only the exact confirmed child, only if empty; never recurse.
            print('PASS disposable directory removed')
        except OSError:
            print('FAIL disposable directory cleanup')
            complete = False
    elif os.path.lexists(fixture):
        print('NOTE unconfirmed fixture directory retained')
        complete = False
    if proc.returncode or b'INSTRUMENTATION_CODE: -1' not in lines or not complete:
        sys.exit('FAIL instrumentation')


if __name__ == '__main__':
    try:
        run()
    except Exception:
        sys.exit('FAIL runner; cleanup unconfirmed')
