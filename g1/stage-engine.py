"""Stage a JS-only DSH plugin boot tree, not a complete DSH installation."""

import argparse
from collections import Counter
import json
import os
from pathlib import Path
import re
import stat
import sys
import tempfile
import zipfile


PROJECT = Path(__file__).resolve().parent
INSTALL = Path('/data/data/com.termux/files/usr/lib/dsh-termux')
ROOTS = ['@deepseek-ai/' + name for name in (
    'dsh-llm-deepseek', 'dsh-bash-local', 'dsh-session-query', 'cordis',
    'dsh-app-boot', 'cordis-plugin-loader', 'dsh-http-proxy', 'dsh-cmdline', 'dsh-plugin-manager',
)] + ['commander']
PACKAGE = re.compile(r'(?:@[a-z0-9][a-z0-9._-]*/)?[a-z0-9][a-z0-9._-]*')
JS = {'.js', '.cjs', '.mjs'}
OMIT = re.compile(r'(?:^|[._-])(?:tests?|fixtures?|examples?|benchmarks?|'
                  r'coverage|scripts|private|secrets?|credentials?|tsconfig|'
                  r'eslint|rollup|webpack|vite|jest|vitest)(?:$|[._-])', re.I)
# Third-party packages don't share the first-party lib/ convention. Only enter
# distribution trees, never search the rest of a package for candidate assets.
DIST_DIRS = {'lib', 'dist', 'esm', 'cjs', 'commonjs', 'es', 'es6', 'modules', 'source', 'src',
             'classes', 'functions', 'internal', 'ranges', 'locales', 'mini', 'v3', 'v4', 'v4-mini'}


def resolve_package(owner, name):
    if not PACKAGE.fullmatch(name) or 'node_modules' in name.split('/'):
        raise ValueError(f'invalid installed package name: {name!r}')
    for base in (owner, *owner.parents):
        if not base.is_relative_to(INSTALL):
            break
        if base.name == 'node_modules':
            continue
        candidate = base / 'node_modules' / name
        # Check each new component before looking inside it, including @scope.
        current = base
        for part in candidate.relative_to(base).parts:
            current /= part
            if current.is_symlink():
                raise ValueError(f'symlink in package lookup: {current}')
            if not current.is_dir():
                break
        else:
            return candidate
    raise ValueError(f'{owner.name}: required package not installed: {name}')


def regular(path):
    if not stat.S_ISREG(path.lstat().st_mode):
        raise ValueError(f'not a regular file: {path}')
    return path


def runtime_files(package):
    yield regular(package / 'package.json')
    first_party = package == INSTALL or package.parent.name == '@deepseek-ai'
    pending = [package]
    while pending:
        directory = pending.pop()
        for path in sorted(directory.iterdir()):
            name = path.name
            if (not re.fullmatch(r'[a-zA-Z0-9_@-][a-zA-Z0-9_@.\-]*', name)
                    or path.is_symlink() or OMIT.search(name) or name == 'node_modules'
                    or re.search(r'(?:^|\.)spec\.|\.config\.', name, re.I)):
                continue
            rel = path.relative_to(package)
            if first_party and rel.parts[0] not in ('lib', 'locale'):
                continue
            if path.is_dir():
                if name in {'bin', 'docs', 'spec', 'specs', '__mocks__', '__snapshots__',
                            'prebuilds', 'native', 'vendor-bin', 'demo'}:
                    continue
                if (not first_party and directory == package and name not in DIST_DIRS
                        and (package.name, name) != ('human-signals', 'build')):
                    continue
                if name == 'src' and (first_party or package.name in {'ajv', 'zod'}):
                    continue
                pending.append(path)
            elif (path.suffix in JS or (directory != package and name == 'package.json')
                  or (path.suffix == '.json' and (rel.parts[0] == 'locale'
                      or (package.name == 'ajv' and rel.parts[:2] == ('dist', 'refs'))
                      or (package.name, rel.as_posix()) in {('mime-db', 'db.json'), ('statuses', 'codes.json')}))):
                yield regular(path)


def stage(output, extras):
    output = output.absolute()
    if (output.suffix != '.zip' or not output.parent.resolve(strict=True).is_relative_to(PROJECT)
            or output.is_symlink()):
        raise ValueError('output must be a .zip in an existing directory under g1')
    if INSTALL.resolve(strict=True) != INSTALL:
        raise ValueError('refusing symlinked DSH installation')
    pending = [resolve_package(INSTALL, name) for name in ROOTS + extras]
    seen = set()
    optional = set()
    while pending:
        package = pending.pop()
        if package in seen:
            continue
        seen.add(package)
        data = json.loads(regular(package / 'package.json').read_bytes())
        # Optional platform binaries and optional plugin capabilities are opt-in.
        peers = data.get('peerDependencies', {})
        soft = {p for p in peers if data.get('peerDependenciesMeta', {}).get(p, {}).get('optional')}
        optional.update(soft | set(data.get('optionalDependencies', {})))
        required = ((set(data.get('dependencies', {})) - set(data.get('optionalDependencies', {})))
                    | (set(peers) - soft))
        pending.extend(resolve_package(package, name) for name in sorted(required))

    counts = Counter()
    total = 0
    # Publish atomically, including when replacing a previous integration build.
    with tempfile.NamedTemporaryFile(dir=output.parent, delete=False) as tmp:
        temp = Path(tmp.name)
    try:
        with zipfile.ZipFile(temp, 'w', zipfile.ZIP_DEFLATED) as archive:
            for package in [INSTALL, *sorted(seen)]:
                for path in runtime_files(package):
                    key = (Path('cli') / path.relative_to(INSTALL) if package == INSTALL
                           else path.relative_to(INSTALL))
                    if key.as_posix() == 'node_modules/@deepseek-ai/node-addon-system/lib/flock.js':
                        source = path.read_text()
                        marker = '    const require = createRequire(import.meta.url);'
                        if source.count(marker) != 1:
                            raise ValueError('unexpected flock loader source')
                        # Only the APK copy uses the installer's read-only native directory.
                        archive.writestr(key.as_posix(), source.replace(marker, """    if (platform === 'android') {
        const mod = { exports: {} };
        process.dlopen(mod, join(dirname(process.execPath), 'libdshflock.so'));
        return binding = mod.exports;
    }
""" + marker))
                    else:
                        archive.write(path, key.as_posix())
                    total += archive.filelist[-1].file_size
                    counts[path.suffix] += 1
        os.replace(temp, output)
    finally:
        temp.unlink(missing_ok=True)
    print(f'{len(seen)} dependency package locations + CLI; {sum(counts.values())} files '
          f'{dict(sorted(counts.items()))}; {total:,} bytes uncompressed, {output.stat().st_size:,} zipped')
    print('Optional edges not followed:', ', '.join(sorted(optional)) or 'none')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('output', type=Path, metavar='output.zip')
    parser.add_argument('packages', nargs='*', help='extra installed package names (not paths)')
    args = parser.parse_args()
    try:
        stage(args.output, args.packages)
    except (OSError, ValueError) as error:
        sys.exit(f'stage-engine: {error}')
