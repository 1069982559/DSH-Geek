"""Embed the two installed JS packages without copying a writable native binary."""
import json
import os
from pathlib import Path
import sys

modules = Path(os.environ['PREFIX']) / 'lib/dsh-termux/node_modules'
files = {}
for name in ('node-addon-native-custom-loader', 'node-addon-require-builtin'):
    for rel in ('package.json', 'lib/index.js'):
        key = f'{name}/{rel}'
        files[key] = (modules / key).read_text()
    if json.loads(files[f'{name}/package.json'])['version'] != '0.1.10':
        sys.exit(f'Unverified loader version: {name}')

Path(sys.argv[2]).write_text("'use strict';\nconst loaderFiles = " + json.dumps(files)
                             + ';\n' + Path(sys.argv[1]).read_text())
