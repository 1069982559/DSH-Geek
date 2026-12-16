"""Build the arm64 APK inputs offline. Never execute the packaged engine."""
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
import zipfile

HERE = Path(__file__).resolve().parent
REPO = HERE.parent / 'dsh-geek'
SRC = Path(os.environ['PREFIX']) / 'lib/dsh-termux'
BRIDGE = REPO / 'runtime/bridge/dsh-geek-bridge'
APK = HERE.parent / 'g1/build/DSH-Geek-G1-com.dshtermux.apk'
BUILD = HERE / 'build'
NATIVE = '''libandroid-support.so libc++_shared.so libcares.so libcrypto.3.so libdshbash.so
libdshbuiltin.so libdshflock.so libdshnode.so libdshpty.so libiconv.so libicudata.79.so libicui18n.79.so
libicuuc.79.so libncursesw.6.so libreadline.8.so libsqlite3.so libssl.3.so libz.1.so'''.split()
GUARD = 'node_modules/@deepseek-ai/dsh-host-webserver/lib/index.js'
FLOCK = 'node_modules/@deepseek-ai/node-addon-system/lib/flock.js'
JS = {'.js', '.mjs', '.cjs'}
RUNTIME_DATA = {
    'node_modules/@earendil-works/pi-ai/dist/providers/data/.manifest.json',
    'node_modules/@img/sharp-wasm32/lib/sharp-wasm32-0.35.5.node.wasm',
    'node_modules/@img/sharp-wasm32/versions.json',
}
SKIP = {'test', 'tests', '__tests__', 'fixture', 'fixtures', 'coverage', 'example', 'examples',
        'bench', 'benchmark', 'docs', '__mocks__', '__snapshots__', 'prebuilds'}
SEAM_PATCH = HERE / 'session-deletion-rc5.diff'
SEAM_PINS = HERE / 'session-deletion-rc5-pins.json'
SEAM_COMPANION = HERE / 'dsh-geek-deletion.mjs'
SEAM_PACKAGE = 'node_modules/@deepseek-ai/dsh-session-persistence-jsonl/lib/dsh-geek-deletion.mjs'


def digest(path):
    with path.open('rb') as f:
        return hashlib.file_digest(f, 'sha256').hexdigest()


def package_files():
    # Only enter installed packages named by the CLI distribution, not arbitrary adjacent dirs.
    manifest = json.loads((SRC / 'package.json').read_bytes())
    if manifest['version'] != '0.2.2-rc.5-termux.1' or SRC.resolve() != SRC:
        raise ValueError('unexpected installed CLI')
    yield SRC / 'package.json'
    yield SRC / 'LICENSE'
    yield from sorted((SRC / 'lib').glob('*.js'))
    pending = [SRC / 'node_modules' / n for n in manifest['dependencies']]
    while pending:
        pkg = pending.pop()
        if not pkg.exists():
            continue  # the CLI distribution lists optional packages for other platforms
        if pkg.resolve() != pkg or not pkg.is_relative_to(SRC / 'node_modules'):
            raise ValueError('unexpected package path')
        first = pkg.parent.name == '@deepseek-ai'
        for directory, dirs, names in os.walk(pkg):
            base = Path(directory)
            if 'node_modules' in dirs:
                dirs.remove('node_modules')
                nested = base / 'node_modules'
                if nested.is_symlink():
                    raise ValueError('unexpected nested package symlink')
                for item in sorted(nested.iterdir()):
                    if item.is_dir() and not item.name.startswith('.') and not item.is_symlink():
                        pending.extend(sorted(item.iterdir()) if item.name.startswith('@') else [item])
            # Bundled skills ship templates with their own docs directories.
            skill = first and base.relative_to(pkg).parts[:1] == ('skills',)
            dirs[:] = sorted(n for n in dirs if (n.lower() not in SKIP or skill and n == 'docs') and not n.startswith('.')
                             and not (base / n).is_symlink())
            if first and base == pkg:
                dirs[:] = [n for n in dirs if n in {'lib', 'locale', 'assets', 'presets', 'dist', 'skills', 'licenses'}]
            for name in sorted(names):
                p = base / name
                if p.is_symlink() or not p.is_file():
                    continue
                if p.relative_to(SRC).as_posix() in RUNTIME_DATA:
                    yield p
                    continue
                if name.startswith('.'):
                    continue
                rel = p.relative_to(pkg)
                if (name == 'package.json' or name.upper().startswith(('LICENSE', 'COPYING', 'NOTICE'))
                    or p.suffix in JS and (name in {'config.js', 'spec.js'}
                                           or not re.search(r'(?:^|\.)(?:test|spec|config)\.', name))
                    or p.suffix == '.json' and (len(rel.parts) > 1 or name in {'db.json', 'codes.json', 'prebuilds.json'})
                    or first and (name.endswith('.patch.yml') or rel.parts[0] in {'assets', 'dist', 'skills', 'locale'}
                                  and p.suffix.lower() in {'.css', '.html', '.webmanifest', '.svg', '.png', '.woff2',
                                                           '.md', '.woff', '.wasm', '.data', '.yaml', '.txt', '.jpg'})):
                    yield p


def restricted_bridge():
    # Preserve upstream inventory + occupancy + native UI/stream + guarded config/deletion handlers.
    # Do not mount companion tasks, phone ownership or speech routes.
    p = BRIDGE / 'lib/index.js'
    if digest(p) != '5db0400ca87e4036ebe24f7e0eee048fba1ca11f9c755be4cbad64415012a1bb':
        raise ValueError('review restricted bridge against changed upstream')
    src = p.read_text()
    def cut(start, end, replacement=''):
        nonlocal src
        left = src.index(start)
        src = src[:left] + replacement + src[src.index(end, left):]
    cut('import { createCompanionScreenLines }', 'import { NativeCore }')
    cut('const CAPABILITIES', 'const ORIGINAL', 'const CAPABILITIES = ["inventory", "occupancy", "native-ui", "native-stream", "plugin-config", "session-deletion", "workspace-write"];\n')
    cut('  // Native plugin protocol:', '  ctx.inject(["webServer"]', '''  // Native plugin protocol: only the service and usage the app's UI needs.
  const native = new NativeCore(ctx, effectiveLimits(options.native), VERSION);
  ctx.effect(() => () => native.dispose(), "dsh-geek-bridge: native core");
  ctx.provide("dshGeek", native.service);
  const usage = createUsage();
  ctx.on('session/event', (session, event) => usage.observe(event));
  ctx.on("internal/plugin", () => native.markDirty());
  let pluginConfig;
  ctx.on("internal/status", (fiber) => { native.markDirty(); pluginConfig?.statusChanged(fiber); });

''')
    cut('    const getSpeechRoutes', '    const handler = async', '''    webCtx.effect(() => () => {
      webDisposed = true;
      pluginConfig = undefined;
    }, "dsh-geek-bridge: plugin config");
    webCtx.effect(() => () => nativeRoutes.dispose(), "dsh-geek-bridge: native routes");
    webCtx.effect(() => webCtx.webServer.registerUpgrade({
      path: STREAM_PATH,
      handler: (req, socket, head) => {
        const rejection = rejectionOf(webCtx, req);
        if (rejection !== undefined) {
          socket.end(`HTTP/1.1 ${rejection} ${STATUS_CODES[rejection]}\\r\\nConnection: close\\r\\nContent-Length: 0\\r\\n\\r\\n`);
          return;
        }
        nativeRoutes.upgrade(req, socket, head);
      },
    }), "dsh-geek-bridge: native stream");

''')
    cut('      if (path === `${PREFIX}/v1/usage', '      if (path === `${SESSIONS_ROOT}')
    cut('      if (path === SPEECH_ROOT', '      if (path.startsWith(`${PREFIX}/v1/`)')
    return src


def seam_overlay(tmp):
    """Patch the installed rc.5 engine in a private copy; never mutate the prefix."""
    pins = json.loads(SEAM_PINS.read_bytes())
    if pins.get('version') != '0.2.2-rc.5-termux.1':
        raise ValueError('unexpected deletion seam version')
    root = tmp / 'seam'
    for rel in pins['files']:
        source = SRC / rel
        before = hashlib.sha256(source.read_bytes()).hexdigest()
        if before != pins['files'][rel]['before']:
            raise ValueError('unexpected deletion seam input: ' + rel)
        target = root / rel
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes(source.read_bytes())
    subprocess.run(['patch', '--batch', '--fuzz=0', '--silent', '-p1'], cwd=root,
                   input=SEAM_PATCH.read_bytes(), check=True)
    overlay = {}
    for rel, pin in pins['files'].items():
        data = (root / rel).read_bytes()
        if hashlib.sha256(data).hexdigest() != pin['after']:
            raise ValueError('unexpected deletion seam result: ' + rel)
        overlay[rel] = data
    overlay[SEAM_PACKAGE] = SEAM_COMPANION.read_bytes()
    return overlay


def stage(tmp):
    overlay = seam_overlay(tmp)
    lib = tmp / 'jniLibs/arm64-v8a'
    lib.mkdir(parents=True)
    if digest(APK) != '4cef2b97f07b1a4ddb7ca66f733097e8cbb7baf4984a12e3ca5f12f15cb1a0fc':
        raise ValueError('unreviewed G1 APK')
    with zipfile.ZipFile(APK) as apk:
        for n in NATIVE:
            (lib / n).write_bytes(apk.read('lib/arm64-v8a/' + n))
    assets = tmp / 'assets/bionic'
    assets.mkdir(parents=True)
    payload = assets / 'engine.zip'
    pins = json.loads((REPO / 'runtime/patches/pins.json').read_bytes())['patches']['route-guard.diff']['0.2.2-rc.1'][GUARD]
    if digest(SRC / GUARD) != pins['before']:
        raise ValueError('unreviewed webserver: cannot enforce upstream route guard')
    guard = subprocess.check_output(['patch', '--batch', '--fuzz=0', '--silent', '-o', '-', str(SRC / GUARD),
                                     str(REPO / 'runtime/patches/route-guard.diff')], cwd=tmp)
    if hashlib.sha256(guard).hexdigest() != pins['after']:
        raise ValueError('route guard result differs from upstream pin')
    with zipfile.ZipFile(payload, 'w', zipfile.ZIP_DEFLATED, compresslevel=5) as z:
        def put(name, data):
            if name in z.NameToInfo or data.startswith(b'\x7fELF'):
                raise ValueError('unexpected duplicate or ELF in JS payload: ' + name)
            info = zipfile.ZipInfo(name)
            z.writestr(info, data, compress_type=zipfile.ZIP_DEFLATED, compresslevel=5)
        for p in sorted(set(package_files())):
            if p.resolve() != p:
                raise ValueError('symlinked input')
            name = p.relative_to(SRC).as_posix()
            data = overlay.get(name, p.read_bytes())
            if name == 'package.json':
                # The web profile resolves bare plugin names from declared installation dependencies.
                manifest = json.loads(data)
                manifest['dependencies']['dsh-geek-bridge'] = json.loads((BRIDGE / 'package.json').read_bytes())['version']
                data = json.dumps(manifest).encode()
            if name == GUARD:
                data = guard
            if name == FLOCK:
                if hashlib.sha256(data).hexdigest() != '9cc36e878b1371a0211fb3364afcc3404c9c213fe39fce0363e2e4fbcfde0762':
                    raise ValueError('unreviewed flock binding')
                data = data.replace(b'    const require = createRequire', b"    if (platform === 'android') {\n        const mod = {exports: {}};\n        process.dlopen(mod, join(dirname(process.execPath), 'libdshflock.so'));\n        return binding = mod.exports;\n    }\n    const require = createRequire")
            put(name, data)
        put('node_modules/node-addon-require-builtin-android-arm64/index.js', b"const p = require('node:path').join(require('node:path').dirname(process.execPath), 'libdshbuiltin.so');\nprocess.dlopen(module, p); module.exports.bindingPath = p;\n")
        for name in ('package.json', 'lib/index.js', 'lib/client.js', 'lib/web-promise.js', 'lib/config-source.js',
                     'lib/plugin-config.js', 'lib/session-deletion.js'):
            data = restricted_bridge().encode() if name == 'lib/index.js' else (BRIDGE / name).read_bytes()
            if name == 'package.json':
                # This is an explicit plugin row, not an installable bundle with companion/PDF support.
                manifest = json.loads(data)
                manifest.pop('dependencies')
                manifest['dsh'].pop('bundle')
                manifest['exports'].pop('./companion/full-context')
                data = json.dumps(manifest).encode()
            put('node_modules/dsh-geek-bridge/' + name, data)
        for p in sorted((BRIDGE / 'lib/native').glob('*.js')):
            put('node_modules/dsh-geek-bridge/lib/native/' + p.name, p.read_bytes())
        put('node_modules/dsh-geek-bridge/lib/usage.js', (BRIDGE / 'lib/usage.js').read_bytes())
        put(SEAM_PACKAGE, overlay[SEAM_PACKAGE])
        for n in ['owner.cjs', 'workbench.yml']:
            put(n, (HERE / n).read_bytes())
        for n in [GUARD, FLOCK, *RUNTIME_DATA, SEAM_PACKAGE, 'node_modules/@mixmark-io/domino/lib/config.js',
                  'node_modules/@deepseek-ai/dsh-tool-cordis/lib/types/config.js',
                  'lib/bin.js', 'node_modules/node-addon-require-builtin/lib/index.js',
                  'node_modules/@deepseek-ai/dsh-web-frontend/dist/index.html',
                  'node_modules/@deepseek-ai/dsh-web-app/presets/standard.patch.yml',
                  'node_modules/@deepseek-ai/dsh-base/cordis.patch.yml']:
            z.getinfo(n)
        size = sum(i.file_size for i in z.filelist)
    meta = dict(sha256=digest(payload), unpackedBytes=size, dshVersion='0.2.2-rc.5',
                bridgeVersion=json.loads((BRIDGE / 'package.json').read_bytes())['version'])
    (assets / 'bundle.json').write_text(json.dumps(meta) + '\n')
    print(f'{len(z.filelist)} runtime files, {size} bytes unpacked; {len(NATIVE)} G1 libraries; {meta}')


if __name__ == '__main__':
    BUILD.mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory(dir=BUILD) as work:
        tmp = Path(work)
        stage(tmp)
        for name in ('assets', 'jniLibs'):
            dest = BUILD / name
            if dest.exists():
                shutil.rmtree(dest)
            (tmp / name).rename(dest)
