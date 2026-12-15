import { spawn } from 'node:child_process'
import { existsSync, mkdirSync, mkdtempSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { dirname, join, resolve } from 'node:path'
import { createInterface } from 'node:readline'
import { fileURLToPath } from 'node:url'

const here = dirname(fileURLToPath(import.meta.url))
const packageRoot = resolve(here, '..')
const engine = resolve(process.env.DSH_ENGINE ?? '/data/data/com.termux/files/usr/lib/dsh-termux')
if (!existsSync(join(engine, 'lib', 'bin.js'))) throw new Error(`engine not found: ${engine}`)

const root = mkdtempSync(join(process.env.TMPDIR ?? tmpdir(), 'geek-native-rpc-'))
const home = join(root, 'home')
const dshHome = join(root, 'dsh')
const workspace = join(dshHome, 'root', 'workspace')
for (const path of [home, dshHome, workspace, join(root, 'tmp'), join(dshHome, 'profiles')]) mkdirSync(path, { recursive: true })

const install = spawn(process.execPath, [join(packageRoot, 'install-profile.mjs'), dshHome], {
  env: { ...process.env, DSH_GEEK_NATIVE_RPC: packageRoot },
  stdio: ['ignore', 'pipe', 'inherit'],
})
await new Promise((resolvePromise, reject) => {
  let output = ''
  install.stdout.on('data', (chunk) => { output += chunk })
  install.on('exit', (code) => code === 0 ? resolvePromise(output) : reject(new Error(`profile install failed: ${code}`)))
})

const prefix = process.env.PREFIX ?? '/data/data/com.termux/files/usr'
const child = spawn(process.execPath, [join(engine, 'lib', 'bin.js'), '--profile', 'geek-native'], {
  cwd: workspace,
  env: {
    HOME: home,
    PREFIX: prefix,
    PATH: `${prefix}/bin:/system/bin`,
    TMPDIR: join(root, 'tmp'),
    SHELL: `${prefix}/bin/bash`,
    LANG: 'en_US.UTF-8',
    DSH_HOME: dshHome,
    DSH_AGENTS_HOME: join(dshHome, 'agents'),
    DSH_TELEMETRY_DISABLED: '1',
    DSH_GEEK_PROFILE: 'geek-native',
  },
  stdio: ['pipe', 'pipe', 'pipe'],
})
child.stderr.on('data', (chunk) => process.stderr.write(chunk))

const pending = new Map()
const notifications = []
let nextId = 1
const reader = createInterface({ input: child.stdout })
reader.on('line', (line) => {
  if (line.trim() === '') return
  let message
  try {
    message = JSON.parse(line)
  } catch {
    process.stderr.write(`non-json stdout: ${line}\n`)
    return
  }
  if (message.id !== undefined && message.method === undefined) {
    const waiter = pending.get(message.id)
    if (waiter === undefined) return
    pending.delete(message.id)
    if (message.error !== undefined) waiter.reject(new Error(`${message.error.code}: ${message.error.message}`))
    else waiter.resolve(message.result)
    return
  }
  if (message.method !== undefined) notifications.push(message)
})
const failure = new Promise((_, reject) => {
  child.on('exit', (code, signal) => reject(new Error(`engine exited ${code ?? signal}`)))
})
const timeout = new Promise((_, reject) => {
  setTimeout(() => reject(new Error('engine probe timed out')), 90000).unref()
})
function request(method, params) {
  const id = nextId++
  const line = JSON.stringify({ jsonrpc: '2.0', id, method, params }) + '\n'
  const answer = new Promise((resolvePromise, reject) => pending.set(id, { resolve: resolvePromise, reject }))
  child.stdin.write(line)
  return Promise.race([answer, failure, timeout])
}

try {
  const initialized = await request('initialize', {
    cwd: workspace,
    provider: 'deepseek-official',
    model: 'deepseek-chat',
    approvalRequests: true,
    capabilities: { userQuestions: true },
  })
  console.log('initialize', JSON.stringify(initialized))
  console.log('geek/ping', JSON.stringify(await request('geek/ping', {})))
  console.log('geek/doctor/status', JSON.stringify(await request('geek/doctor/status', {})))
  console.log('geek/sessions/list', JSON.stringify(await request('geek/sessions/list', {})))
  console.log('geek/agents/list', JSON.stringify(await request('geek/agents/list', {})))
  console.log('geek/models/list', JSON.stringify(await request('geek/models/list', {})))
  console.log('notifications', notifications.map((message) => message.method).join(','))
  await Promise.race([request('shutdown', {}), failure.catch(() => {})])
  console.log('done', root)
} finally {
  reader.close()
  child.stdin.end()
  setTimeout(() => child.kill('SIGKILL'), 5000).unref()
}
