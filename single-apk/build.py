"""Build a guest-only com.termux APK. Never invokes adb, installs packages, or reads Termux HOME data."""
import hashlib
import re
import os
from pathlib import Path
import shutil
import struct
import subprocess as sp
import tarfile
import tempfile
import xml.etree.ElementTree as ET
from zipfile import ZipFile, ZipInfo, ZIP_DEFLATED, ZIP_STORED

ROOT = Path(__file__).resolve().parent
ARTIFACTS = ROOT / 'artifacts'
OUT = ROOT / 'build'
BASE = Path(os.environ.get('BASELINE', ROOT.parent.parent / 'DSH-Geek')) / 'full-android-build'
APP = BASE / 'project/app/build/app'
GEEK = APP / 'outputs/flutter-apk/app-arm64-release.apk'
MERGED = APP / 'intermediates/merged_manifests/arm64Release/processArm64ReleaseManifest/AndroidManifest.xml'
SDK = BASE / 'sdk/platforms/android-36/android.jar'
REV = '6e2689f55295fa444be8ac8592c527c2c5ef3253'
ALIGN = BASE / 'sdk/build-tools/36.0.0/zipalign'
NS = '{http://schemas.android.com/apk/res/android}'


def output(*args):
    return sp.check_output(args, text=True).strip()


def check(path, digest):
    with path.open('rb') as f:
        if hashlib.file_digest(f, 'sha256').hexdigest() != digest:
            raise ValueError(f'Unexpected digest: {path}')


def manifest(w):
    ET.register_namespace('android', NS[1:-1])
    root = ET.fromstring(MERGED.read_bytes())
    root.set('package', 'com.termux')
    root.set(NS+'versionCode', '54')
    root.set(NS+'versionName', '1.7.2+54')
    root.find('uses-sdk').set(NS+'targetSdkVersion', '28')
    root.remove(next(p for p in root.findall('uses-permission') if p.get(NS+'name') == 'com.termux.permission.RUN_COMMAND'))
    app = root.find('application')
    app.set(NS+'label', 'DSH Geek')
    app.set(NS+'extractNativeLibs', 'true')  # The provisioning PIE must exist as an executable file.
    # Keep the original Flutter channel's component private. An activity alias is
    # also sufficient for PackageManager.getActivityInfo() in V17 MainActivity.
    old = next(a for a in app.findall('activity') if a.get(NS+'name') == 'dev.dshgeek.probe.DemoActivity')
    old.set(NS+'name', 'com.termux.app.TerminalActivity')
    for index, (name, launcher) in enumerate([('dev.dshgeek.probe.DemoActivity', False), ('com.termux.app.TermuxActivity', True)], 1):
        alias = ET.Element('activity-alias', {NS+'name': name, NS+'targetActivity': old.get(NS+'name'),
                                             NS+'exported': str(launcher).lower()})
        app.insert(list(app).index(old) + index, alias)
        if launcher:
            alias.set(NS+'label', 'DSH Geek Terminal')
            f = ET.SubElement(alias, 'intent-filter')
            ET.SubElement(f, 'action', {NS+'name': 'android.intent.action.MAIN'})
            ET.SubElement(f, 'category', {NS+'name': 'android.intent.category.LAUNCHER'})
    for node in root.iter():
        for key, value in list(node.attrib.items()):
            if value.startswith('@') and not value.startswith('@android:'):
                node.set(key, '@*com.dshtermux:'+value[1:])
            elif value.startswith('com.dshtermux.'):
                node.set(key, 'com.termux.'+value[len('com.dshtermux.'):])
    src = w / 'AndroidManifest.xml'
    ET.ElementTree(root).write(src, encoding='utf-8', xml_declaration=True)
    sp.run(['aapt2', 'link', '--manifest', src, '-I', SDK, '-I', GEEK, '-o', w/'manifest.apk'], check=True)
    with ZipFile(w/'manifest.apk') as z:
        return z.read('AndroidManifest.xml')


def dex(w):
    repo = Path(os.environ.get('TERMUX_SOURCE', OUT/'termux-app'))
    if not repo.exists():
        sp.run(['git', 'clone', '--depth', '1', '--branch', 'v0.118.0', 'https://github.com/termux/termux-app.git', repo], check=True)
    # Only consume the selected commit, not potentially modified checkout files.
    with (w/'source.tar').open('wb') as f:
        sp.run(['git', '-C', repo, 'archive', REV, 'terminal-view/src/main/java', 'terminal-emulator/src/main/java', 'LICENSE.md'], stdout=f, check=True)
    with tarfile.open(w/'source.tar') as ar:
        ar.extractall(w, filter='data')
    classes, dexdir = w/'classes', w/'dex'
    classes.mkdir(); dexdir.mkdir()
    anno, = (BASE/'gradle-home/caches/modules-2/files-2.1/androidx.annotation/annotation-jvm/1.9.1').glob('*/annotation-jvm-1.9.1.jar')
    check(anno, '1e343917ebf27ba96fe4dc52b1cad7fd32b738fbc6355bb6cd5b3b305d7212d0')
    sp.run(['javac', '--release', '8', '-proc:none', '-cp', f'{SDK}:{anno}', '-d', classes,
            *sorted(w.rglob('*.java')), *sorted(ROOT.glob('*.java'))], check=True)
    sp.run(['jar', 'cf', w/'term.jar', '-C', classes, '.'], check=True)
    sp.run(['d8', '--release', '--min-api', '29', '--lib', SDK, '--classpath', anno, '--output', dexdir, w/'term.jar'], check=True)
    return (dexdir/'classes.dex').read_bytes()


def engine(w):
    lib = BASE/'gradle-9.3.1/lib'
    stdlib = lib/'kotlin-stdlib-2.2.21.jar'
    src = BASE/'project/app/android/app/src/main/kotlin/io/github/ccch1mneyyy/dsh_app/runtime/TermuxEngine.kt'
    check(src, 'f106940db7be34764443097674a35a1562f303c7a9ca5f519cfab4f3e20ab526')
    text = src.read_text()
    # Keep the entire peer/proof handshake and verify(port, token) from the pinned
    # source. Substitute only host selection, launch, and local child ownership.
    a = text.index('        if (context.checkSelfPermission')
    b = text.index('        val script', a)
    text = text[:a] + '''        ProvisionRuntime.prepare(context) { builder ->
            synchronized(this) {
                if (closed) throw Failure("Termux setup cancelled")
                builder.start().also { owned = it }
            }
        }
        if (closed) return
''' + text[b:]
    a = text.index('            val command = Intent(')
    b = text.index('            val until', a)
    text = text[:a] + '''            val child = synchronized(this) {
                if (closed) return
                DirectHost.start(context, script, server.localPort, peer, proof).also { owned = it }
            }
            try {
''' + text[b:]
    text = text.replace('    private var listener:', '    private var owned: Process? = null\n    private var listener:')
    text = text.replace('        closed = true', '        closed = true\n        owned?.destroy()')
    text = text.replace('            }\n        }\n    }\n\n    private fun verify(', '''            }
            } finally {
                close()
                DirectHost.reap(child)
            }
        }
    }

    private fun verify(''')
    text = text.replace('Termux helper did not connect; check allow-external-apps and the Termux installation',
                        'Local Termux helper did not connect; check the provisioned Node runtime')
    text = text[:text.index('        // Flutter caches guestRoot')] + '''        fun enabled(context: Context): Boolean {
            java.io.File("/data/data/com.termux/files/home/.local/share/dsh-go").mkdirs()
            return true
        }
    }
}
'''
    (w/'TermuxEngine.kt').write_text(text)
    compiler = os.pathsep.join(str(lib/j) for j in ('kotlin-compiler-embeddable-2.2.21.jar', stdlib.name,
        'kotlinx-coroutines-core-jvm-1.10.2.jar', 'kotlin-script-runtime-2.2.21.jar', 'kotlin-reflect-2.2.21.jar', 'annotations-24.0.1.jar'))
    sp.run(['java', '-Xmx512m', '-cp', compiler, 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect',
             '-jvm-target', '1.8', '-classpath', f'{SDK}:{stdlib}:{w / "term.jar"}', '-d', w/'engine.jar', w/'TermuxEngine.kt',
             ROOT/'DirectHost.kt', ROOT/'ProvisionRuntime.kt'], check=True)
    folder = w/'engine'; folder.mkdir()
    sp.run(['d8', '--release', '--min-api', '29', '--lib', SDK, '--classpath', stdlib, '--classpath', w/'term.jar',
            '--output', folder, w/'engine.jar'], check=True)
    dexlib = OUT/'dexlib2-2.5.2.jar'
    if not dexlib.exists():
        sp.run(['curl', '-q', '-fLsS', '--proto', '=https', '--proto-redir', '=https', '-o', dexlib,
                'https://repo.maven.apache.org/maven2/org/smali/dexlib2/2.5.2/dexlib2-2.5.2.jar'], check=True)
    check(dexlib, '5a5c8982d8bd7d6e3bb1a0713049e3c78b719ec32b20f6b619885cec30a0dd61')
    cp = f'{dexlib}:{lib}/guava-33.4.6-jre.jar:{lib}/failureaccess-1.0.3.jar:{lib}/jsr305-3.0.2.jar'
    with ZipFile(GEEK) as g:
        (w/'donor.dex').write_bytes(g.read('classes2.dex'))
    sp.run(['java', '-Xmx768m', '-cp', cp, ROOT/'tools/ReplaceEngine.java', w/'donor.dex', w/'classes2.dex'], check=True)
    return (folder/'classes.dex').read_bytes()


def build(w, host):
    xml, code, hostcode = manifest(w), dex(w), engine(w)
    supervisor = w/'libdsh-provision.so'
    sp.run(['clang', '--target=aarch64-linux-android29', '-std=c11', '-O2', '-Wall', '-Wextra', '-Werror',
            '-fPIE', '-pie', ROOT/'provision/supervisor.c', '-o', supervisor], check=True)
    apk, aligned, signed = (w/name for name in ['unsigned.apk', 'aligned.apk', 'signed.apk'])
    # Preserve the donor ZIP payloads without recompressing hundreds of MB of
    # native libraries. zipalign rebuilds offsets after the surgical replacement.
    shutil.copyfile(GEEK, apk)
    sp.run(['zip', '-q', '-d', apk, 'AndroidManifest.xml', 'resources.arsc', 'classes2.dex',
            'assets/termux-engine.js',
            'assets/flutter_assets/assets/pets/*',
            'assets/flutter_assets/assets/whale_island/*'], check=True)
    resource_dump = output('aapt2', 'dump', 'resources', str(GEEK))
    icon_files: dict[str, dict[str, str]] = {}
    current_icon: str | None = None
    for line in resource_dump.splitlines():
        match = re.match(r'\s*resource 0x[0-9a-f]+ mipmap/(ic_launcher\S*)', line)
        if match:
            current_icon = match.group(1)
            icon_files.setdefault(current_icon, {})
            continue
        match = re.match(r'\s*\((mdpi|hdpi|xhdpi|xxhdpi|xxxhdpi)\) \(file\) (\S+) type=PNG', line)
        if match and current_icon is not None:
            icon_files[current_icon][match.group(1)] = match.group(2)
    replace_icons: dict[str, bytes] = {}
    for icon, files in icon_files.items():
        variant = next((name for name in ('frost', 'night', 'ink') if f'_{name}' in icon), 'mist')
        kind = 'foreground' if icon.endswith('_foreground') else 'legacy'
        for density, path in files.items():
            replace_icons[path] = (ROOT/'icons'/f'{variant}-{kind}-{density}.png').read_bytes()
    if replace_icons:
        sp.run(['zip', '-q', '-d', apk, *replace_icons.keys()], check=True)

    with ZipFile(GEEK) as g, ZipFile(host) as t, ZipFile(apk, 'a') as z:
        table = bytearray(g.read('resources.arsc'))
        off = 12 + struct.unpack_from('<I', table, 16)[0]
        if struct.unpack_from('<HHII', table, off)[:2] != (0x200, 288) or table[off+12:off+38].decode('utf-16le') != 'com.dshtermux':
            raise ValueError('Unexpected V17 resource table layout')
        table[off+12:off+268] = 'com.termux'.encode('utf-16le').ljust(256, b'\0')
        for name, data, compress in [('AndroidManifest.xml', xml, 8), ('resources.arsc', table, 0), ('classes6.dex', code, 0),
                                     ('classes2.dex', (w/'classes2.dex').read_bytes(), 0), ('classes7.dex', hostcode, 0),
                                     ('assets/single-apk/termux-LICENSE.md', (w/'LICENSE.md').read_bytes(), 8)]:
            z.writestr(ZipInfo(name), data, compress)
        for path, data in replace_icons.items():
            z.writestr(ZipInfo(path), data, ZIP_DEFLATED)
        for lib in ('libtermux.so', 'libtermux-bootstrap.so'):
            name = 'lib/arm64-v8a/'+lib
            z.writestr(ZipInfo(name), t.read(name), ZIP_DEFLATED, compresslevel=1)
        helper = g.read('assets/termux-engine.js')
        if hashlib.sha256(helper).hexdigest() != '3a518f96aedd3402848d970ad3852d5e167c1c5fd578e44035a425a69e1f6365':
            raise ValueError('Unexpected V17 Termux helper')
        # The pinned image store uses objects/, not file-objects/. Keep the same
        # private-root, no-clobber publication and stock digest verification.
        old = b"target.startsWith(root + '/file-objects/') || target.startsWith(root + '/files/')"
        if helper.count(old) != 1:
            raise ValueError('Unexpected attachment publication guard')
        helper = helper.replace(old, old + b" || target.startsWith(root + '/objects/')")
        old = b"    const pty = require(prefix + '/lib/dsh-termux/node_modules/node-pty');"
        if helper.count(old) != 1:
            raise ValueError('Unexpected Termux helper launch point')
        launch_env = b'''    const launchEnv = {};
    try {
      const envText = fs.readFileSync(cwd + '/launch.env', 'utf8');
      if (envText.length <= 65536) {
        const reserved = new Set(['HOME', 'PREFIX', 'PATH', 'SHELL', 'TMPDIR', 'TERM',
          'DSH_HOME', 'DSH_AGENTS_HOME', 'DSH_TELEMETRY_DISABLED']);
        for (const line of envText.split(/\\r?\\n/)) {
          if (!line || line.startsWith('#')) continue;
          const split = line.indexOf('=');
          if (split <= 0) continue;
          const key = line.slice(0, split).trim();
          if (!/^[A-Za-z_][A-Za-z0-9_]*$/.test(key) || reserved.has(key)) continue;
          launchEnv[key] = line.slice(split + 1);
        }
      }
    } catch {}
'''
        helper = helper.replace(old, launch_env + old)
        old = b"        DSH_HOME: data + '/engine', DSH_AGENTS_HOME: data + '/agents', DSH_TELEMETRY_DISABLED: '1' },"
        if helper.count(old) != 1:
            raise ValueError('Unexpected Termux helper environment')
        helper = helper.replace(old, old[:-2] + b", ...launchEnv },")
        # The helper's Android attachment publication preload is pinned to one engine build.
        for old, new in [
            (b"require(cli + '/package.json').version !== '0.2.2-rc.5-termux.1'", b"require(cli + '/package.json').version !== '0.3.0-rc.2-termux.1'"),
            (b"require(pkg + '/package.json').version !== '0.2.2-rc.5'", b"require(pkg + '/package.json').version !== '0.3.0-rc.2'"),
            (b"'ff717f87226b59d6224aff67796b43d5fd72b98d0e74fa91a952affaf3285f9d'", b"'8eae0130e2c3f36352f3ce1aaeaed49c04886d9f77528d399612eafb06108fa9'"),
        ]:
            if helper.count(old) != 1:
                raise ValueError('Unexpected Termux helper attachment pin: ' + old.decode())
            helper = helper.replace(old, new)
        z.writestr('assets/termux-engine.js', helper, ZIP_DEFLATED)
        z.write(supervisor, 'lib/arm64-v8a/libdsh-provision.so', ZIP_DEFLATED)
        z.write(ROOT/'provision/install.bash', 'assets/single-apk/install.bash', ZIP_DEFLATED)
        z.write(ROOT/'seam.tar.gz', 'assets/single-apk/seam.tar.gz', ZIP_DEFLATED)
        z.write(ARTIFACTS/'dsh.tgz', 'assets/single-apk/artifacts/dsh.tgz', ZIP_STORED)
    sp.run([ALIGN, '-f', '4', apk, aligned], check=True)
    key, password = OUT/'single-guest.p12', OUT/'single-guest.pass'
    sp.run(['apksigner', 'sign', '--ks', key, '--ks-key-alias', 'guest', '--ks-pass', 'file:'+str(password),
            '--v1-signing-enabled', 'false', '--v4-signing-enabled', 'false', '--out', signed, aligned], check=True)
    cert = output('apksigner', 'verify', '--verbose', '--print-certs', signed)
    if 'certificate SHA-256 digest: 7ef2f69ece9b7538e4fd59f4381f5885cba67cbab795421590e7dc3daaf12a0f' not in cert:
        raise ValueError('Not the existing guest upgrade signer')
    sp.run([ALIGN, '-c', '4', signed], check=True)
    with ZipFile(signed) as z:
        if len(z.namelist()) != len(set(z.namelist())) or z.testzip(): raise ValueError('Invalid output ZIP')
    badge = output('aapt2', 'dump', 'badging', signed)
    for item in ("name='com.termux' versionCode='54'", "minSdkVersion:'29'", "targetSdkVersion:'28'", "native-code: 'arm64-v8a'"):
        if item not in badge: raise ValueError('Unexpected APK manifest: '+item)
    dest = OUT/'DSH-Geek-v54.apk'
    signed.replace(dest)
    print(output('sha256sum', dest))


if __name__ == '__main__':
    os.umask(0o077)
    OUT.mkdir(exist_ok=True)
    host = Path(os.environ['TERMUX_APK']) if 'TERMUX_APK' in os.environ else Path(output('pm', 'path', 'com.termux').removeprefix('package:'))
    check(host, '10b412fa0aca5a4585c367a446f8e63525bdc9a7b8dfce2d3f84c2f148e19e21')
    check(GEEK, '458b33cc737aaa2d1a3b234ab74ae8808cc160a63cb7fc730ced695e94b1115f')
    check(ROOT/'seam.tar.gz', 'eb6feaf2b568a544dd3d05fcf2a7e93e1b19ac93f99e69e7f07029d62a515472')
    check(ARTIFACTS/'dsh.tgz', '6774caf7d9b1d88189a6282dd005c8c0cfd47ba5074bc5a713ba9d02c39f454b')
    check(MERGED, '1717085e55518d57542e8f472d5c2545944765cfb754a46114231c35887e532c')
    check(SDK, 'd9eb9da824d9e247a352f570f01e1169e725b2954bca9e283a71786c59b59f9a')
    check(ALIGN, 'bd5f8e093a75274c0a41e4982edfa87ad67065f0e00e0400dc47566674fd7828')
    with tempfile.TemporaryDirectory(dir=OUT) as tmp:
        build(Path(tmp), host)
