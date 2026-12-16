"""Read a finished engine.zip without extracting or executing the engine."""
import sys
from zipfile import ZipFile


with ZipFile(sys.argv[1]) as engine:
    entries = engine.namelist()
    for name in (
        'node_modules/turndown/lib/turndown.cjs.js',
        'node_modules/@mixmark-io/domino/lib/config.js',
        'node_modules/@deepseek-ai/dsh-tool-cordis/lib/types/config.js',
        'node_modules/@earendil-works/pi-ai/dist/providers/data/.manifest.json',
        'node_modules/@img/sharp-wasm32/lib/sharp-wasm32-0.35.5.node.wasm',
        'node_modules/@img/sharp-wasm32/versions.json',
    ):
        if entries.count(name) != 1 or not engine.read(name):
            sys.exit('Missing, empty or duplicate runtime entry: ' + name)
print('PASS runtime_entries')
