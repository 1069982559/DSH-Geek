"""Package the live app against the offline full-src resolution, for kernel only."""

import gzip
import hashlib
import io
import json
import os
from pathlib import Path
import re
import tarfile
import tempfile
from urllib.parse import unquote, urljoin, urlsplit


build = Path(__file__).resolve().parent
app = build.parent / 'dsh-geek/app'
stage = app / 'build/full-src'
tools = build.parent / 'toolchain'
flutter = tools / 'flutter'
hosted = tools / 'home/.pub-cache/hosted/pub.dev'
config = stage / 'app/.dart_tool/package_config.json'
out = build / 'downloads/rk-full-src.tar.gz'
packages = json.loads(config.read_text())['packages']
members = {}
portable = []

for p in packages:
    name = p['name']
    if not re.fullmatch('[a-z][a-z0-9_]*', name) or p['packageUri'] != 'lib/':
        raise ValueError(f'Unexpected package layout: {name}')
    uri = urlsplit(urljoin(config.as_uri(), p['rootUri']))
    if uri.scheme != 'file' or uri.netloc or uri.query or uri.fragment:
        raise ValueError(f'Expected local package: {name}')
    root = Path(unquote(uri.path))
    if name == 'dsh_app' and root == stage / 'app':
        root = app
    elif not (root == stage / 'packages' / name or root == flutter / 'packages' / name
              or root == flutter / 'bin/cache/pkg' / name
              or (root.parent == hosted and root.name.startswith(name + '-'))):
        raise ValueError(f'Unexpected package root: {root}')
    if not root.is_dir() or root.resolve() != root:
        raise ValueError(f'Missing or linked package: {root}')
    prefix = f'src/pkgs/{name}/lib'
    if prefix in members:
        raise ValueError(f'Duplicate package: {name}')
    members[prefix] = None  # Native-only and lint packages have no Dart sources.
    portable.append(dict(name=name, rootUri=f'../pkgs/{name}/', packageUri='lib/',
                         languageVersion=p['languageVersion']))
    lib = root / 'lib'
    for base, dirs, files in os.walk(lib):
        dirs[:] = [d for d in dirs if not d.startswith('.')]
        for filename in files:
            if filename.startswith('.') or not filename.endswith('.dart'):
                continue
            source = Path(base) / filename
            members[f'{prefix}/{source.relative_to(lib)}'] = source

registrant = '.dart_tool/flutter_build/dart_plugin_registrant.dart'
plugin = stage / 'app' / registrant
for name, path in re.findall(r"^import 'package:([^/]+)/([^']+)'", plugin.read_text(), re.M):
    if f'src/pkgs/{name}/lib/{path}' not in members:
        raise ValueError(f'Missing registrant input: {name}/{path}')
for language in ('', '_en', '_zh'):
    if f'src/pkgs/dsh_app/lib/l10n/gen/app_localizations{language}.dart' not in members:
        raise ValueError(f'Missing generated localization: {language}')

sdk = 'flutter_patched_sdk_product/platform_strong.dill'
members['src/' + sdk] = flutter / 'bin/cache/artifacts/engine/common' / sdk
members['src/' + registrant] = plugin
members['src/.dart_tool/package_config.json'] = (json.dumps(
    dict(configVersion=2, packages=portable), indent=2) + '\n').encode()

with tempfile.NamedTemporaryFile(dir=out.parent, delete=False) as tmp:
    try:
        with gzip.GzipFile(filename='', fileobj=tmp, mode='wb', mtime=0, compresslevel=3) as gz, \
                tarfile.open(fileobj=gz, mode='w|') as tar:
            for dest, source in sorted(members.items()):
                info = tarfile.TarInfo(dest)
                if source is None:
                    info.type, info.mode = tarfile.DIRTYPE, 0o755
                    tar.addfile(info)
                    continue
                if isinstance(source, Path):
                    if source.resolve(strict=True) != source or not source.is_file():
                        raise ValueError(f'Not a regular unlinked input: {source}')
                    source = source.read_bytes()
                info.size = len(source)
                tar.addfile(info, io.BytesIO(source))
        tmp.flush()
        os.replace(tmp.name, out)
    finally:
        Path(tmp.name).unlink(missing_ok=True)
print(f'{hashlib.sha256(out.read_bytes()).hexdigest()}  {out}')
