import { cpSync, existsSync, mkdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs'
import { dirname, join, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

const here = dirname(fileURLToPath(import.meta.url))
const source = resolve(process.env.DSH_GEEK_NATIVE_RPC ?? here)
const home = resolve(process.argv[2] ?? process.env.DSH_HOME ?? '')
if (home === '' || home === '/' || !existsSync(join(home, 'profiles'))) {
  throw new Error('usage: node install-profile.mjs <DSH_HOME> (with profiles/)')
}
const profile = join(home, 'profiles', 'geek-native')
const packageDir = join(profile, 'node_modules', '@dsh-geek', 'native-rpc')
mkdirSync(dirname(packageDir), { recursive: true })
mkdirSync(profile, { recursive: true })
if (existsSync(packageDir)) rmSync(packageDir, { recursive: true, force: true })
cpSync(source, packageDir, { recursive: true })
for (const file of ['package.json', 'cordis.patch.yml', 'pnpm-workspace.yaml']) {
  writeFileSync(join(profile, file), readFileSync(join(here, 'profile', file)))
}
writeFileSync(join(profile, 'cordis.yml'), '# dsh profile root\n[]\n')
console.log(profile)
