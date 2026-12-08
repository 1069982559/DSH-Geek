"""Prepare the native host once, then package any matching release AOT UI offline."""
import argparse
import hashlib
import mmap
import os
from pathlib import Path
import re
import shutil
import struct
import subprocess
import sys
import tempfile
import xml.etree.ElementTree as ET
from zipfile import ZipFile, ZIP_DEFLATED

from deps import ROOT, CACHE, ENGINE, artifacts, digest

G1 = ROOT.parent / 'g1/build'
BASE = G1 / 'DSH-Geek-G1-com.dshtermux.apk'
BASE_SHA = '4cef2b97f07b1a4ddb7ca66f733097e8cbb7baf4984a12e3ca5f12f15cb1a0fc'
OUT = ROOT / 'build'
HOST = OUT / 'host.apk'
ANDROID = Path(os.getenv('ANDROID_JAR', Path.home() / 'android-sdk/platforms/android-34/android-34/android.jar')).resolve()
JAVA = ROOT / 'MainActivity.java'
G1_API = [G1.parent / 'src' / name for name in ('AgentTurn.java', 'CredentialStore.java')]
MANIFEST = ROOT / 'AndroidManifest.xml'


def run(*args, capture=False, cwd=None):
    return subprocess.run(args, cwd=cwd, stdout=subprocess.PIPE if capture else None,
                          timeout=300, check=True, text=True).stdout


def prepare(work):
    jars, packages, overlays = [], set(), []
    services = {}
    for p, _, _ in artifacts():
        if p.name == 'engine.jar':
            continue
        if p.suffix == '.aar':
            dest = work / p.stem
            with ZipFile(p) as aar:
                packages.add(ET.fromstring(aar.read('AndroidManifest.xml')).attrib['package'])
                for name in aar.namelist():
                    if name.startswith('res/') or name == 'classes.jar' or (name.startswith('libs/') and name.endswith('.jar')):
                        f = Path(aar.extract(name, dest))
                        if f.suffix == '.jar':
                            jars.append(f)
                if (dest / 'res').exists():
                    flat = dest / 'flat.zip'
                    run('aapt2', 'compile', '--dir', dest / 'res', '-o', flat)
                    overlays.extend(['-R', flat])
        else:
            jars.append(p)
    for p in jars:
        with ZipFile(p) as jar:
            for name in jar.namelist():
                if name.startswith('META-INF/services/') and not name.endswith('/'):
                    services.setdefault(name, set()).update(jar.read(name).decode().splitlines())
    apk = work / 'host.apk'
    gen = work / 'gen'
    run('aapt2', 'link', '-I', ANDROID, '--manifest', MANIFEST, '--auto-add-overlay',
        '--java', gen, '--extra-packages', ':'.join(sorted(packages)), '-o', apk, *overlays)
    classes = work / 'classes'
    classes.mkdir()
    # These implementations already live in the pinned base classes.dex.
    api = work / 'g1-api'
    api.mkdir()
    run('javac', '--release', '8', '-proc:none', '-cp', ANDROID, '-d', api, *G1_API)
    run('javac', '--release', '8', '-proc:none', '-cp', os.pathsep.join(map(str, [ANDROID, api, *jars])),
        '-d', classes, JAVA, *gen.rglob('*.java'))
    bridge = work / 'bridge.jar'
    run('jar', 'cf', bridge, '-C', classes, '.')
    dex = work / 'dex'
    dex.mkdir()
    run('d8', '--release', '--thread-count', '2', '--min-api', '29', '--lib', ANDROID, '--classpath', api,
        '--output', dex, bridge, *jars)
    with ZipFile(CACHE / 'engine.jar') as engine:
        lib = engine.extract('lib/arm64-v8a/libflutter.so', work)
    run('llvm-strip', '--strip-unneeded', lib)
    with ZipFile(apk, 'a', ZIP_DEFLATED, compresslevel=1) as host:
        host.write(lib, 'lib/arm64-v8a/libflutter.so')
        for i, f in enumerate(sorted(dex.glob('*.dex')), 2):
            host.write(f, f'classes{i}.dex')
        for name, lines in services.items():
            host.writestr(name, '\n'.join(sorted(lines)) + '\n')
    apk.replace(HOST)


def signer(apk):
    text = run('apksigner', 'verify', '--verbose', '--print-certs', apk, capture=True)
    m = set(re.findall(r'^.*? certificate SHA-256 digest: ([0-9a-f]{64})$', text, re.M))
    if len(m) != 1 or not re.search(r'Verified using v[23] scheme .*: true', text):
        raise SystemExit('Expected a single certificate and v2 or v3 signature')
    return m.pop()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--prepare', action='store_true', help='rebuild cached Java host without frontend inputs')
    parser.add_argument('--assets', type=Path, default=ROOT / 'stage/flutter_assets')
    parser.add_argument('--libapp', type=Path, default=ROOT / 'stage/libapp.so')
    parser.add_argument('--sample', action='store_true', help='label output as a sample')
    args = parser.parse_args()
    os.umask(0o077)
    OUT.mkdir(exist_ok=True)
    if digest(BASE) != BASE_SHA:
        raise SystemExit('Expected the pinned G1 workspace APK; refusing to replace its resource table')
    if (ROOT.parent / 'toolchain/flutter/bin/cache/engine.stamp').read_text().strip() != ENGINE:
        raise SystemExit('Flutter SDK engine does not match release embedding')
    run(sys.executable, ROOT / 'deps.py')
    with tempfile.TemporaryDirectory(dir=OUT) as tmp:
        work = Path(tmp)
        os.environ.update(JAVA_TOOL_OPTIONS=f'-Xmx448m -XX:ActiveProcessorCount=2 -XX:+UseSerialGC -XX:-UsePerfData -Djava.io.tmpdir={tmp}',
                          TMPDIR=tmp, HOME=tmp, ANDROID_USER_HOME=tmp)
        base_signer = signer(BASE)
        stamp = OUT / 'host.stamp'
        key = hashlib.sha256(''.join(digest(p) for p in [ANDROID, JAVA, *G1_API, MANIFEST, Path(__file__), ROOT/'deps.py', ROOT/'dependencies.sha256']).encode()).hexdigest()
        if args.prepare or not HOST.exists() or not stamp.exists() or stamp.read_text() != key + digest(HOST):
            prepare(work)
            stamp.write_text(key + digest(HOST))
        if args.prepare:
            print('Prepared', HOST)
            return
        if not args.libapp.is_file() or not (args.assets / 'AssetManifest.bin').is_file():
            raise SystemExit('Supply --libapp PATH and --assets FLUTTER_ASSETS_DIR (requires AssetManifest.bin)')
        with args.libapp.open('rb') as f:
            header = f.read(20)
        if header[:6] != b'\x7fELF\x02\x01' or header[16:20] != b'\x03\x00\xb7\x00':
            raise SystemExit('libapp.so is not a little-endian AArch64 ELF shared object')
        symbols = run('llvm-readelf', '--dyn-syms', '--wide', args.libapp, capture=True)
        if not all('_kDartSnapshot' + part in symbols for part in ('Data', 'Text')):
            raise SystemExit('libapp.so lacks Dart AOT snapshot exports')
        with args.libapp.open('rb') as f, mmap.mmap(f.fileno(), 0, access=mmap.ACCESS_READ) as data:
            if not re.search(rb'6b959e9909a17b8e29b0663a6d99e646product [^\x00]{0,200}arm64 android compressed-pointers\x00', data):
                raise SystemExit('libapp.so snapshot format or runtime configuration differs from pinned engine')
        apk = work / 'unsigned.apk'
        shutil.copyfile(HOST, apk)
        with ZipFile(BASE) as base, ZipFile(apk, 'a', ZIP_DEFLATED, compresslevel=1) as out:
            for i in base.infolist():
                if i.filename.startswith(('assets/', 'lib/')) or i.filename == 'classes.dex':
                    with base.open(i) as src, out.open(i.filename, 'w') as dst:
                        shutil.copyfileobj(src, dst, 1024 * 1024)
            out.write(args.libapp, 'lib/arm64-v8a/libapp.so')
            for path in sorted(args.assets.rglob('*')):
                if path.is_symlink():
                    raise SystemExit(f'Symlink in asset bundle: {path.name}')
                if path.is_file():
                    out.write(path, 'assets/flutter_assets/' + path.relative_to(args.assets).as_posix())
        signed = work / 'signed.apk'
        run('apksigner', 'sign', '--ks', G1 / 'local-probe.keystore', '--ks-key-alias', 'probe',
            '--ks-pass', 'file:' + str(G1 / 'local-probe.keystore.pass'), '--key-pass', 'file:' + str(G1 / 'local-probe.keystore.pass'), '--out', signed, apk)
        if signer(signed) != base_signer:
            raise SystemExit('Signer differs from pinned G1 v8')
        badging = run('aapt2', 'dump', 'badging', signed, capture=True)
        if "name='com.dshtermux' versionCode='10'" not in badging or "launchable-activity: name='com.dshtermux.MainActivity'" not in badging:
            raise SystemExit('Unexpected APK manifest')
        with ZipFile(signed) as z, ZipFile(BASE) as base:
            if len(z.namelist()) != len(set(z.namelist())) or z.testzip():
                raise SystemExit('Bad final APK archive')
            for i in base.infolist():
                if i.filename.startswith(('assets/', 'lib/')) or i.filename == 'classes.dex':
                    if (i.CRC, i.file_size) != (z.getinfo(i.filename).CRC, z.getinfo(i.filename).file_size):
                        raise SystemExit(f'G1 payload mismatch: {i.filename}')
            r = z.getinfo('resources.arsc')
            with signed.open('rb') as f:
                f.seek(r.header_offset + 26)
                n, extra = struct.unpack('<HH', f.read(4))
            if r.compress_type != 0 or (r.header_offset + 30 + n + extra) % 4:
                raise SystemExit('Unaligned or compressed Android resource table')
        target = OUT / ('DSH-Geek-G1-v10' + ('-sample' if args.sample else '') + '.apk')
        signed.replace(target)
        print(digest(target), target)


if __name__ == '__main__':
    main()
