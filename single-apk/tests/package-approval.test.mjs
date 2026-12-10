import { readFile } from 'node:fs/promises';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const here = dirname(fileURLToPath(import.meta.url));
const installer = await readFile(join(here, '../provision/install.bash'), 'utf8');
const start = installer.indexOf('const geekSystemPackage');
const end = installer.indexOf('const geekApprovePackageInstall');
if (start < 0 || end <= start) throw new Error('tool-bash package classifier not found');
const source = installer.slice(start, end) + '\nexport { geekIsPackageInstall };\n';
const module = await import('data:text/javascript;base64,' + Buffer.from(source).toString('base64'));

const asks = [
  'apt-get update && apt-get install -y curl',
  'pkg install -y jq',
  'dpkg -i foo.deb',
  'apk add curl',
  'DEBIAN_FRONTEND=noninteractive apt-get install -y curl',
  'sudo -E apt-get install -y curl',
  'npm install lodash',
  'npm install --prefix /tmp/project lodash',
  'pnpm add @scope/pkg',
  'pnpm dlx create-dsh-plugin',
  'yarn add left-pad',
  'npx --yes cowsay hi',
  'sudo -E pnpm i -g pnpm',
  'env NPM_CONFIG_CACHE=/tmp npm ci',
];
for (const command of asks) {
  if (!module.geekIsPackageInstall(command)) throw new Error(`expected install: ${command}`);
}

for (const command of [
  'git status',
  'echo "apt install curl"',
  'command -v apt',
  'npm run install',
  'npm test -- --install',
  'npm view install',
  'npm install --help',
  'npx --help',
  'pnpm exec node --version',
]) {
  if (module.geekIsPackageInstall(command)) throw new Error(`expected pass: ${command}`);
}
console.log('package-classifier: ok');
