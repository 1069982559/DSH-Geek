"""Compile just the local widget, using the read-only SDK and existing Pub packages."""
import json
import os
from pathlib import Path
import re
import subprocess

from deps import ROOT, ENGINE

t = ROOT.parent / 'toolchain'
sdk = t / 'flutter'
cache = sdk / 'bin/cache'
assert (cache / 'engine.stamp').read_text().strip() == ENGINE
engine = cache / 'artifacts/engine'
work = ROOT / 'build/sample'
assets = work / 'flutter_assets'
assets.mkdir(parents=True, exist_ok=True)
env = {k: os.environ[k] for k in ('PATH', 'PREFIX', 'LD_PRELOAD') if k in os.environ}
env.update(HOME=str(work), TMPDIR=str(work), DART_SUPPRESS_ANALYTICS='true', FLUTTER_SUPPRESS_ANALYTICS='true')
pub = t / 'home/.pub-cache/hosted/pub.dev'
packages = [sdk/'packages/flutter', cache/'pkg/sky_engine', *(pub/p for p in
            'characters-1.4.1 collection-1.19.1 listen-1.0.1 material_color_utilities-0.13.0 meta-1.19.0 vector_math-2.4.4'.split())]
records = []
for p in packages:
    spec = (p/'pubspec.yaml').read_text()
    records.append(dict(name=re.search(r'^name:\s*(\w+)', spec, re.M)[1], rootUri=p.as_uri(),
                        packageUri='lib/', languageVersion=re.search(r'^  sdk:\s*[^\d\n]*(\d+\.\d+)', spec, re.M)[1]))
config = work / 'package_config.json'
config.write_text(json.dumps(dict(configVersion=2, packages=records)))
dill = work / 'app.dill'
subprocess.run([cache/'dart-sdk/bin/dartaotruntime', '--old_gen_heap_size=384', cache/'dart-sdk/bin/snapshots/frontend_server_aot.dart.snapshot',
                '--sdk-root', engine/'common/flutter_patched_sdk_product', '--target=flutter', '--aot', '--tfa',
                '-Ddart.vm.product=true', '--packages', config, '--output-dill', dill, ROOT/'sample.dart'],
               cwd=work, env=env, timeout=180, check=True)
subprocess.run([engine/'android-arm64-release/linux-arm64/gen_snapshot', '--old_gen_heap_size=384',
                '--snapshot_kind=app-aot-elf', '--strip', '--elf=' + str(work/'libapp.so'), dill],
               cwd=work, env=env, timeout=240, check=True)
# StandardMessageCodec encoding of the empty asset map. No external widget assets.
(assets/'AssetManifest.bin').write_bytes(b'\x0d\x00')
(assets/'FontManifest.json').write_text('[]')
print('Sample staged:', work)
