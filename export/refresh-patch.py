"""Print a candidate patch from allowlisted files; never write to the upstream checkout."""
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile

here = Path(__file__).resolve().parent
src = (here.parent / 'dsh-go').resolve()
rev = (here / 'upstream-revision').read_text().strip()
paths = (here / 'upstream-files').read_text().splitlines()
env = dict(os.environ, GIT_OPTIONAL_LOCKS='0')


def git(*args, data=None):
    return subprocess.check_output(['git', '-C', src, *args], input=data, env=env)


if git('rev-parse', 'HEAD').decode().strip() != rev:
    sys.exit('Unexpected upstream commit')
changed = set(os.fsdecode(git('diff', '--no-renames', '--name-only', '-z', rev)).split('\0')[:-1])
changed.update(os.fsdecode(git('ls-files', '-o', '--exclude-standard', '-z')).split('\0')[:-1])
changed = {name for name in changed
           if not (name.startswith('app/test/') and name.endswith('.png'))
           and name not in {'app/pubspec.lock', 'packages/dsh_client/pubspec.lock'}}
if changed - set(paths):
    sys.exit('Review upstream paths not in export/upstream-files before refreshing')
objects = git('rev-parse', '--path-format=absolute', '--git-path', 'objects').decode().strip()
with tempfile.TemporaryDirectory() as tmp:
    obj = Path(tmp, 'objects')
    obj.mkdir()
    env.update(GIT_OBJECT_DIRECTORY=str(obj), GIT_ALTERNATE_OBJECT_DIRECTORIES=objects,
               GIT_INDEX_FILE=str(Path(tmp, 'index')))
    git('read-tree', rev)
    for name in paths:
        p = src / name
        if not name.startswith(('app/', 'docs/guide/', 'packages/dsh_client/', 'packages/dsh_remote/', 'runtime/bridge/')) or p.resolve() != p or not p.is_file():
            sys.exit(f'Review missing or unsafe source: {name}')
        data = p.read_bytes()
        if b'\0' in data:
            sys.exit(f'Not text: {name}')
        if name == 'app/android/app/build.gradle.kts':
            # The legacy engineering signer used literals. Export only a local file reference.
            data = re.sub(rb'(?m)^(\s*(?:storePassword|keyPassword) = )"[^"\n]+"$',
                          rb'\1file(storeFile!!.path + ".pass").readText().trimEnd()', data)
        oid = git('hash-object', '-w', '--stdin', data=data).decode().strip()
        mode = '100755' if p.stat().st_mode & 0o111 else '100644'
        git('update-index', '--add', '--cacheinfo', f'{mode},{oid},{name}')
    patch = git('diff', '--cached', '--full-index', '--no-color', '--no-renames', '--no-ext-diff',
                '--no-textconv', '--src-prefix=a/', '--dst-prefix=b/', rev)
    sys.stdout.buffer.write(patch)
