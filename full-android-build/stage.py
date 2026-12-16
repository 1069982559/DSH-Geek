"""Mirror Android build inputs from the live worktree, not the Git objects."""

import filecmp
import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile


root = Path(__file__).resolve().parent
up = (root.parent / 'dsh-geek').resolve(strict=True)
stage = root / 'project'
manifest = stage / '.stage-files.json'
if stage.is_symlink():
    raise SystemExit('Refusing a linked project directory')
if stage.exists() and not manifest.exists():
    # Do not merge the old, whole-repository archive (including test fixtures)
    # into the Android-only tree or discard a previous build.
    backup = Path(tempfile.mkdtemp(prefix='previous-stage-', dir=root / 'tmp'))
    stage.rename(backup / 'project')
    print(f'Previous stage preserved in {backup}')
stage.mkdir(exist_ok=True)
previous = set(json.loads(manifest.read_text())) if manifest.exists() else set()
paths = ['app/pubspec.yaml', 'app/l10n.yaml', 'app/lib', 'app/assets', 'app/shaders',
         'app/android/build.gradle.kts', 'app/android/gradle.properties',
         'app/android/settings.gradle.kts', 'app/android/gradle/wrapper/gradle-wrapper.properties',
         'app/android/app/build.gradle.kts', 'app/android/app/proguard-rules.pro',
         'runtime/patches', 'tooling/build_number.py', 'tooling/check_runtime_bundle.py']
for variant in ('main', 'debug', 'profile', 'arm64', 'geek'):
    paths.append('app/android/app/src/' + variant)
for package in ('dartssh2', 'dsh_client', 'dsh_remote', 'dsh_tavern'):
    paths.extend(f'packages/{package}/{p}' for p in ('pubspec.yaml', 'lib', 'assets', 'bin', 'LICENSE*'))

def git_files(*args):
    data = subprocess.check_output(['git', '--no-optional-locks', '-C', up, 'ls-files', '-z',
                                    *args, '--', *paths])
    return set(map(os.fsdecode, data.split(b'\0')[:-1]))

tracked = git_files('--cached')
files = set()
for name in sorted(tracked | git_files('--others', '--exclude-standard')):
    rel = Path(name)
    src = up / rel
    if not src.exists():  # tracked deletion
        continue
    if any(p.startswith('.') for p in rel.parts) or rel.name in {
        'local.properties', 'key.properties', 'google-services.json', 'credentials.json',
        'config.json', 'secrets.json', 'GeneratedPluginRegistrant.java',
    } or rel.suffix.lower() in {'.jks', '.keystore', '.pem', '.p12', '.key', '.pfx'}:
        continue
    if name not in tracked and rel.suffix.lower() not in {
        '.dart', '.kt', '.java', '.xml', '.arb', '.png', '.webp', '.svg', '.ttf', '.frag',
        '.glsl', '.diff', '.wav', '.js', '.mjs', '.css', '.html', '.onnx',
        '.md', '.json', '.yml',
    }:
        raise SystemExit(f'Review unexpected untracked build input: {rel}')
    dst = stage / rel
    if src.resolve() != src or dst.resolve() != dst or not src.is_file():
        raise SystemExit(f'Refusing non-regular or linked build input: {rel}')
    files.add(name)
    if not dst.exists() or not filecmp.cmp(src, dst, shallow=False):
        dst.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(src, dst)

for name in previous - files:
    dst = stage / name
    if not dst.resolve().is_relative_to(stage):
        raise SystemExit(f'Invalid previous stage path: {name}')
    dst.unlink(missing_ok=True)
manifest.write_text(json.dumps(sorted(files)))
print(f'Staged {len(files)} worktree files; removed {len(previous - files)} stale inputs')
