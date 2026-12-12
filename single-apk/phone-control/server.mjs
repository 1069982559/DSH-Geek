#!/usr/bin/env node
import { execFile } from 'node:child_process';
import { constants as fsConstants } from 'node:fs';
import { access, mkdir, readFile, stat, writeFile } from 'node:fs/promises';
import { homedir } from 'node:os';
import { basename, join } from 'node:path';
import { createInterface } from 'node:readline';
import { promisify } from 'node:util';

const execFileAsync = promisify(execFile);
const SERVER_NAME = 'android-control';
const SERVER_VERSION = '0.2.0';
const TMP = process.env.DSH_PHONE_MCP_TMP || join(homedir(), '.local/share/dsh-go/phone-mcp');
const TIMEOUT = Number(process.env.DSH_PHONE_MCP_TIMEOUT_MS || 20_000);
const MAX_BUFFER = 32 * 1024 * 1024;

const KEYCODES = {
  home: 3,
  back: 4,
  call: 5,
  endcall: 6,
  volume_up: 24,
  volume_down: 25,
  power: 26,
  camera: 27,
  clear: 28,
  tab: 61,
  space: 62,
  enter: 66,
  delete: 67,
  menu: 82,
  search: 84,
  escape: 111,
  sleep: 223,
  wakeup: 224,
  recents: 187,
  app_switch: 187,
};

const rootState = { checked: false, su: null, available: false };
const adbState = { path: null, checked: false };
let adbConfigCache;

function q(value) {
  return `'${String(value).replaceAll("'", "'\\''")}'`;
}

async function executable(path) {
  try {
    await access(path, fsConstants.X_OK);
    return true;
  } catch {
    return false;
  }
}

async function findSu() {
  if (rootState.su !== null) return rootState.su;
  const candidates = [
    process.env.DSH_PHONE_MCP_SU,
    '/system/bin/su',
    '/system/xbin/su',
    '/sbin/su',
    '/debug_ramdisk/su',
    '/data/adb/magisk/su',
  ].filter(Boolean);
  for (const path of candidates) {
    if (await executable(path)) {
      rootState.su = path;
      return path;
    }
  }
  try {
    const { stdout } = await execFileAsync('which', ['su'], { timeout: 3000 });
    const path = stdout.trim().split('\n').find(Boolean);
    if (path && await executable(path)) {
      rootState.su = path;
      return path;
    }
  } catch {}
  rootState.su = '';
  return '';
}

function suEnv() {
  const path = [
    process.env.PATH,
    '/system/bin',
    '/system/xbin',
    '/sbin',
    '/debug_ramdisk',
  ].filter(Boolean).join(':');
  return { ...process.env, PATH: path };
}

async function run(file, args, { timeout = TIMEOUT } = {}) {
  try {
    const result = await execFileAsync(file, args, {
      timeout,
      maxBuffer: MAX_BUFFER,
      env: suEnv(),
    });
    return result;
  } catch (error) {
    const detail = [error?.stderr, error?.stdout, error?.message].filter(Boolean).join('\n').trim();
    throw new Error(`${basename(file)} failed${detail ? `: ${detail}` : ''}`);
  }
}

async function runBuffer(file, args, { timeout = TIMEOUT } = {}) {
  try {
    const result = await execFileAsync(file, args, {
      timeout,
      maxBuffer: MAX_BUFFER,
      encoding: 'buffer',
      env: suEnv(),
    });
    return result.stdout;
  } catch (error) {
    const detail = [error?.stderr?.toString(), error?.stdout?.toString(), error?.message].filter(Boolean).join('\n').trim();
    throw new Error(`${basename(file)} failed${detail ? `: ${detail}` : ''}`);
  }
}

async function runAsRoot(command, args, options) {
  const su = await findSu();
  if (!su) throw new Error('root is not available: no su binary was found');
  try {
    return await run(su, ['0', command, ...args], options);
  } catch (first) {
    const line = [command, ...args].map(q).join(' ');
    try {
      return await run(su, ['-c', line], options);
    } catch {
      throw first;
    }
  }
}

async function hasRoot() {
  if (rootState.checked) return rootState.available;
  rootState.checked = true;
  try {
    const out = await runAsRoot('id', ['-u'], { timeout: 8000 });
    rootState.available = out.stdout.trim() === '0';
  } catch {
    rootState.available = false;
  }
  return rootState.available;
}

async function findAdb() {
  if (adbState.checked) return adbState.path;
  adbState.checked = true;
  const candidates = [
    process.env.DSH_PHONE_ADB,
    process.env.PREFIX ? `${process.env.PREFIX}/bin/adb` : null,
    '/data/data/com.termux/files/usr/bin/adb',
    '/data/data/com.dshtermux/files/usr/bin/adb',
  ].filter(Boolean);
  for (const path of candidates) {
    if (await executable(path)) {
      adbState.path = path;
      return path;
    }
  }
  try {
    const { stdout } = await execFileAsync('which', ['adb'], { timeout: 3000 });
    const path = stdout.trim().split('\n').find(Boolean);
    if (path && await executable(path)) {
      adbState.path = path;
      return path;
    }
  } catch {}
  adbState.path = '';
  return '';
}

async function adbInfo() {
  const path = await findAdb();
  if (!path) {
    return { path: null, version: null, devices: [], serial: null, hint: 'Install android-tools in Termux to use wireless ADB.' };
  }
  let version = '';
  try { version = (await run(path, ['version'])).stdout.trim().split('\n')[0]; } catch {}
  let devices = [];
  try { devices = await adbDevices(); } catch {}
  let serial = null;
  try { serial = await adbSelectedSerial(); } catch {}
  return { path, version, devices, serial };
}

async function adbDevices() {
  const path = await findAdb();
  if (!path) throw new Error('adb is not installed');
  const { stdout } = await run(path, ['devices']);
  const devices = [];
  for (const line of stdout.split('\n').slice(1)) {
    const [serial, state] = line.trim().split(/\s+/);
    if (serial && state) devices.push({ serial, state });
  }
  return devices;
}

async function loadAdbConfig() {
  if (adbConfigCache !== undefined) return adbConfigCache;
  try {
    adbConfigCache = JSON.parse(await readFile(join(TMP, 'adb.json'), 'utf8'));
  } catch {
    adbConfigCache = {};
  }
  return adbConfigCache;
}

async function saveAdbConfig(config) {
  await ensureTmp();
  adbConfigCache = config;
  await writeFile(join(TMP, 'adb.json'), `${JSON.stringify(config, null, 2)}\n`, { mode: 0o600 });
}

async function adbSelectedSerial() {
  const path = await findAdb();
  if (!path) return null;
  const config = await loadAdbConfig();
  let devices = await adbDevices();
  const live = devices.filter((device) => device.state === 'device').map((device) => device.serial);
  if (config.serial && live.includes(config.serial)) return config.serial;
  if (config.host && config.port) {
    const target = `${config.host}:${config.port}`;
    if (!live.includes(target)) {
      try { await run(path, ['connect', target]); } catch {}
      devices = await adbDevices();
    }
    const connected = devices.filter((device) => device.state === 'device').map((device) => device.serial);
    if (connected.includes(target)) return target;
  }
  if (live.length === 1) return live[0];
  return null;
}

async function adbReady() {
  try {
    return (await adbSelectedSerial()) !== null;
  } catch {
    return false;
  }
}

async function adbShell(command, args, options) {
  const path = await findAdb();
  const serial = await adbSelectedSerial();
  if (!path) throw new Error('adb is not installed; install android-tools in Termux');
  if (!serial) throw new Error('no wireless ADB device is connected; run phone_adb_connect first');
  const remote = [command, ...args].map(q).join(' ');
  return run(path, ['-s', serial, 'shell', remote], options);
}

async function adbExecOut(args, options) {
  const path = await findAdb();
  const serial = await adbSelectedSerial();
  if (!path) throw new Error('adb is not installed; install android-tools in Termux');
  if (!serial) throw new Error('no wireless ADB device is connected; run phone_adb_connect first');
  return runBuffer(path, ['-s', serial, 'exec-out', ...args], options);
}

async function backendKind() {
  if (await adbReady()) return 'adb';
  if (await hasRoot()) return 'root';
  return 'direct';
}

async function android(command, args, { forceRoot = false, timeout = TIMEOUT } = {}) {
  const kind = await backendKind();
  if (kind === 'adb') return adbShell(command, args, { timeout });
  if (kind === 'root') return runAsRoot(command, args, { timeout });
  if (forceRoot) throw new Error('root or wireless ADB is required for this action');
  return run(command, args, { timeout });
}

async function captureScreenshot(path) {
  const kind = await backendKind();
  if (kind === 'adb') {
    const data = await adbExecOut(['screencap', '-p']);
    await writeFile(path, data, { mode: 0o600 });
    return;
  }
  if (kind === 'root') {
    await runAsRoot('screencap', ['-p', path]);
    return;
  }
  throw new Error('root or wireless ADB is required for screenshots');
}

async function ensureTmp() {
  await mkdir(TMP, { recursive: true });
  return TMP;
}

function decodeXml(value) {
  return value
    .replaceAll('&quot;', '"')
    .replaceAll('&apos;', "'")
    .replaceAll('&lt;', '<')
    .replaceAll('&gt;', '>')
    .replaceAll('&amp;', '&');
}

function attr(source, name) {
  const match = new RegExp(`\\b${name}="([^"]*)"`).exec(source);
  return match ? decodeXml(match[1]) : '';
}

function parseBounds(value) {
  const match = /^\[(\d+),(\d+)\]\[(\d+),(\d+)\]$/.exec(value);
  if (!match) return null;
  const [x1, y1, x2, y2] = match.slice(1).map(Number);
  return { x1, y1, x2, y2, x: Math.round((x1 + x2) / 2), y: Math.round((y1 + y2) / 2), width: x2 - x1, height: y2 - y1 };
}

function parseUi(xml, limit = 160) {
  const nodes = [];
  const re = /<node\b([^>]*?)\/?>/g;
  let match;
  while ((match = re.exec(xml)) && nodes.length < limit) {
    const raw = match[1];
    const bounds = parseBounds(attr(raw, 'bounds'));
    if (!bounds) continue;
    const text = attr(raw, 'text');
    const desc = attr(raw, 'content-desc');
    const resource = attr(raw, 'resource-id');
    const cls = attr(raw, 'class');
    const clickable = attr(raw, 'clickable') === 'true';
    if (!text && !desc && !resource && !clickable) continue;
    nodes.push({
      text,
      desc,
      resource,
      class: cls,
      clickable,
      focusable: attr(raw, 'focusable') === 'true',
      enabled: attr(raw, 'enabled') !== 'false',
      selected: attr(raw, 'selected') === 'true',
      bounds,
    });
  }
  return nodes;
}

function text(value) {
  return { content: [{ type: 'text', text: typeof value === 'string' ? value : JSON.stringify(value, null, 2) }] };
}

function failure(message) {
  return { isError: true, content: [{ type: 'text', text: String(message) }] };
}

async function phoneInfo() {
  const root = await hasRoot();
  let screen = {};
  try {
    const size = await android('wm', ['size'], { forceRoot: true });
    const density = await android('wm', ['density'], { forceRoot: true });
    const sizeMatch = /(?:Override|Physical) size:\s*(\d+)x(\d+)/.exec(size.stdout);
    const densityMatch = /(?:Override|Physical) density:\s*(\d+)/.exec(density.stdout);
    screen = { width: sizeMatch ? Number(sizeMatch[1]) : null, height: sizeMatch ? Number(sizeMatch[2]) : null, density: densityMatch ? Number(densityMatch[1]) : null };
  } catch {}
  const prop = async (name) => {
    try { return (await run('getprop', [name])).stdout.trim(); } catch { return ''; }
  };
  return text({
    root,
    su: rootState.su || null,
    model: await prop('ro.product.model'),
    device: await prop('ro.product.device'),
    android: await prop('ro.build.version.release'),
    sdk: await prop('ro.build.version.sdk'),
    screen,
    adb: await adbInfo(),
    tmp: TMP,
  });
}

async function phoneScreenshot({ include_image = false } = {}) {
  const dir = await ensureTmp();
  const path = join(dir, `screen-${Date.now()}.png`);
  await captureScreenshot(path);
  const info = await stat(path);
  const result = [{ type: 'text', text: JSON.stringify({ path, bytes: info.size }, null, 2) }];
  if (include_image) {
    const data = await readFile(path);
    result.push({ type: 'image', data: data.toString('base64'), mimeType: 'image/png' });
  }
  return { content: result };
}

async function phoneUiDump({ raw = false, max_nodes = 160 } = {}) {
  const kind = await backendKind();
  let path;
  let xml;
  if (kind === 'adb') {
    path = `/data/local/tmp/dsh-phone-ui-${process.pid}-${Date.now()}.xml`;
    await adbShell('uiautomator', ['dump', '--compressed', path], { timeout: 25_000 });
    xml = (await adbExecOut(['cat', path])).toString('utf8');
    try { await adbShell('rm', ['-f', path]); } catch {}
  } else {
    const dir = await ensureTmp();
    path = join(dir, `ui-${Date.now()}.xml`);
    await android('uiautomator', ['dump', '--compressed', path], { forceRoot: true, timeout: 25_000 });
    xml = await readFile(path, 'utf8');
  }
  if (raw) return text(xml);
  return text({ path, nodes: parseUi(xml, Math.max(1, Math.min(500, Number(max_nodes) || 160))) });
}

async function phoneTap({ x, y }) {
  if (!Number.isInteger(x) || !Number.isInteger(y) || x < 0 || y < 0) throw new Error('x and y must be non-negative integers');
  await android('input', ['tap', String(x), String(y)], { forceRoot: true });
  return text({ ok: true, x, y });
}

async function phoneSwipe({ x1, y1, x2, y2, duration_ms = 300 }) {
  for (const [name, value] of Object.entries({ x1, y1, x2, y2 })) {
    if (!Number.isInteger(value) || value < 0) throw new Error(`${name} must be a non-negative integer`);
  }
  const duration = Math.max(1, Math.min(10_000, Number(duration_ms) || 300));
  await android('input', ['swipe', String(x1), String(y1), String(x2), String(y2), String(duration)], { forceRoot: true });
  return text({ ok: true, x1, y1, x2, y2, duration_ms: duration });
}

async function phoneKey({ key, long_press = false }) {
  const raw = typeof key === 'number' ? key : KEYCODES[String(key).toLowerCase()];
  if (!Number.isInteger(raw) || raw < 0) throw new Error(`unknown key: ${key}`);
  const args = ['keyevent'];
  if (long_press) args.push('--longpress');
  args.push(String(raw));
  await android('input', args, { forceRoot: true });
  return text({ ok: true, key: typeof key === 'string' ? key.toLowerCase() : raw, keycode: raw, long_press });
}

async function adbKeyboardAvailable() {
  try {
    const { stdout } = await android('pm', ['list', 'packages', 'com.android.adbkeyboard']);
    return stdout.trim().length > 0;
  } catch {
    return false;
  }
}

async function phoneText(args) {
  const input = String(args?.text ?? '');
  const submit = args?.submit === true;
  if (!input) throw new Error('text is empty');
  if (/[^\x00-\x7F]/.test(input)) {
    if (!(await adbKeyboardAvailable())) {
      throw new Error('non-ASCII input needs ADBKeyboard (com.android.adbkeyboard); ASCII input uses input text');
    }
    await android('am', ['broadcast', '-a', 'ADB_INPUT_TEXT', '--es', 'msg', input], { forceRoot: true });
  } else {
    await android('input', ['text', input.replaceAll(' ', '%s')], { forceRoot: true });
  }
  if (submit) await android('input', ['keyevent', '66'], { forceRoot: true });
  return text({ ok: true, length: input.length, submit });
}

async function resolveActivity(packageName) {
  const { stdout } = await android('cmd', ['package', 'resolve-activity', '--brief', packageName], { forceRoot: true });
  const line = stdout.trim().split('\n').map((s) => s.trim()).filter(Boolean).pop() || '';
  return line.includes('/') ? line : '';
}

async function phoneOpenApp({ package: packageName, activity, uri, action }) {
  if (uri) {
    const args = ['start', '-a', action || 'android.intent.action.VIEW', '-d', uri];
    const out = await android('am', args, { forceRoot: true });
    return text({ ok: true, command: `am ${args.join(' ')}`, output: out.stdout.trim() });
  }
  if (!packageName) throw new Error('package or uri is required');
  const component = activity
    ? (activity.includes('/') ? activity : `${packageName}/${activity}`)
    : await resolveActivity(packageName);
  if (!component) throw new Error(`could not resolve a launcher activity for ${packageName}`);
  const args = ['start', '-n', component];
  const out = await android('am', args, { forceRoot: true });
  return text({ ok: true, component, output: out.stdout.trim() });
}

async function phoneForeground() {
  const { stdout } = await android('dumpsys', ['window'], { forceRoot: true });
  const focusMatch = /mCurrentFocus=Window\{([^}]*)\}/.exec(stdout);
  const focus = focusMatch?.[1].split(/\s+/).find((part) => part.includes('/')) || null;
  const appMatch = /mFocusedApp=ActivityRecord\{([^}]*)\}/.exec(stdout);
  const app = appMatch?.[1].split(/\s+/).find((part) => part.includes('/')) || null;
  return text({ focus, app });
}

async function phoneAdbStatus() {
  return text(await adbInfo());
}

async function phoneAdbPair({ port, code, host = '127.0.0.1' } = {}) {
  const path = await findAdb();
  if (!path) throw new Error('adb is not installed; install android-tools in Termux');
  if (!Number.isInteger(port) || port < 1 || port > 65535) throw new Error('port must be 1..65535');
  const pairingCode = String(code ?? '').trim();
  if (!pairingCode) throw new Error('pairing code is required');
  const out = await run(path, ['pair', `${host}:${port}`, pairingCode], { timeout: 30_000 });
  return text({ ok: true, output: out.stdout.trim(), stderr: out.stderr.trim() });
}

async function phoneAdbConnect({ port, host = '127.0.0.1' } = {}) {
  const path = await findAdb();
  if (!path) throw new Error('adb is not installed; install android-tools in Termux');
  if (!Number.isInteger(port) || port < 1 || port > 65535) throw new Error('port must be 1..65535');
  const target = `${host}:${port}`;
  const out = await run(path, ['connect', target], { timeout: 30_000 });
  const connected = `${out.stdout}\n${out.stderr}`.trim();
  if (!/connected to|already connected/i.test(connected)) {
    throw new Error(`adb connect failed: ${connected || 'no output'}`);
  }
  await saveAdbConfig({ host, port, serial: target });
  return text({ ok: true, serial: target, output: out.stdout.trim(), stderr: out.stderr.trim() });
}

async function phoneAdbDisconnect() {
  const path = await findAdb();
  if (!path) throw new Error('adb is not installed; install android-tools in Termux');
  const config = await loadAdbConfig();
  const target = config.serial || (config.host && config.port ? `${config.host}:${config.port}` : null);
  if (target) {
    try { await run(path, ['disconnect', target]); } catch {}
  }
  await saveAdbConfig({});
  return text({ ok: true, serial: null });
}

async function phoneAdbDiscover() {
  const path = await findAdb();
  if (!path) throw new Error('adb is not installed; install android-tools in Termux');
  try {
    const out = await run(path, ['mdns', 'services'], { timeout: 15_000 });
    return text({ ok: true, output: out.stdout.trim(), stderr: out.stderr.trim() });
  } catch (error) {
    return text({ ok: false, error: error.message, hint: 'If adb mdns is unsupported, read the pairing and connect ports from Developer options > Wireless debugging on the phone.' });
  }
}

const TOOLS = [
  {
    name: 'phone_adb_status',
    description: 'Report the adb binary/version, connected wireless devices, selected serial, and the saved connection. Install android-tools in Termux first.',
    inputSchema: { type: 'object', properties: {}, additionalProperties: false },
    run: phoneAdbStatus,
  },
  {
    name: 'phone_adb_pair',
    description: 'Pair with Android wireless debugging. Use the pairing port and six-digit code shown in Developer options > Wireless debugging.',
    inputSchema: {
      type: 'object',
      properties: {
        port: { type: 'integer', minimum: 1, maximum: 65535 },
        code: { type: 'string' },
        host: { type: 'string', default: '127.0.0.1' },
      },
      required: ['port', 'code'],
      additionalProperties: false,
    },
    run: phoneAdbPair,
  },
  {
    name: 'phone_adb_connect',
    description: 'Connect to Android wireless debugging on the given host/port. Usually 127.0.0.1 and the connect port shown in Developer options.',
    inputSchema: {
      type: 'object',
      properties: {
        port: { type: 'integer', minimum: 1, maximum: 65535 },
        host: { type: 'string', default: '127.0.0.1' },
      },
      required: ['port'],
      additionalProperties: false,
    },
    run: phoneAdbConnect,
  },
  {
    name: 'phone_adb_disconnect',
    description: 'Disconnect and clear the saved wireless ADB connection.',
    inputSchema: { type: 'object', properties: {}, additionalProperties: false },
    run: phoneAdbDisconnect,
  },
  {
    name: 'phone_adb_discover',
    description: 'Try adb mdns discovery for wireless debugging pairing/connect services. Some adb builds do not support mdns.',
    inputSchema: { type: 'object', properties: {}, additionalProperties: false },
    run: phoneAdbDiscover,
  },
  {
    name: 'phone_info',
    description: 'Read Android model, version, screen geometry, root and ADB availability, and the server temp directory.',
    inputSchema: { type: 'object', properties: {}, additionalProperties: false },
    run: phoneInfo,
  },
  {
    name: 'phone_screenshot',
    description: 'Capture the current screen to a PNG on the phone. Set include_image to return it as image content. Secure/DRM screens may be black.',
    inputSchema: { type: 'object', properties: { include_image: { type: 'boolean', default: false } }, additionalProperties: false },
    run: phoneScreenshot,
  },
  {
    name: 'phone_ui_dump',
    description: 'Dump the accessibility UI tree and return compact nodes with text, resource id, class, clickability, and bounds (including a tap center).',
    inputSchema: {
      type: 'object',
      properties: {
        raw: { type: 'boolean', default: false },
        max_nodes: { type: 'integer', minimum: 1, maximum: 500, default: 160 },
      },
      additionalProperties: false,
    },
    run: phoneUiDump,
  },
  {
    name: 'phone_tap',
    description: 'Tap screen coordinates in pixels. Use phone_ui_dump or phone_screenshot to choose coordinates.',
    inputSchema: { type: 'object', properties: { x: { type: 'integer', minimum: 0 }, y: { type: 'integer', minimum: 0 } }, required: ['x', 'y'], additionalProperties: false },
    run: phoneTap,
  },
  {
    name: 'phone_swipe',
    description: 'Swipe between two screen coordinates in pixels.',
    inputSchema: {
      type: 'object',
      properties: {
        x1: { type: 'integer', minimum: 0 }, y1: { type: 'integer', minimum: 0 },
        x2: { type: 'integer', minimum: 0 }, y2: { type: 'integer', minimum: 0 },
        duration_ms: { type: 'integer', minimum: 1, maximum: 10000, default: 300 },
      },
      required: ['x1', 'y1', 'x2', 'y2'],
      additionalProperties: false,
    },
    run: phoneSwipe,
  },
  {
    name: 'phone_key',
    description: 'Press a named Android key (home, back, recents, enter, tab, delete, escape, volume_up, volume_down, power, wakeup, sleep) or a numeric keycode.',
    inputSchema: {
      type: 'object',
      properties: { key: { oneOf: [{ type: 'string' }, { type: 'integer', minimum: 0 }] }, long_press: { type: 'boolean', default: false } },
      required: ['key'],
      additionalProperties: false,
    },
    run: phoneKey,
  },
  {
    name: 'phone_text',
    description: 'Type ASCII text into the focused field. Non-ASCII text requires ADBKeyboard. submit presses Enter after typing.',
    inputSchema: {
      type: 'object',
      properties: { text: { type: 'string' }, submit: { type: 'boolean', default: false } },
      required: ['text'],
      additionalProperties: false,
    },
    run: phoneText,
  },
  {
    name: 'phone_open_app',
    description: 'Open an app by package (and optional activity) or open a URI/intent with the VIEW action.',
    inputSchema: {
      type: 'object',
      properties: { package: { type: 'string' }, activity: { type: 'string' }, uri: { type: 'string' }, action: { type: 'string' } },
      additionalProperties: false,
    },
    run: phoneOpenApp,
  },
  {
    name: 'phone_foreground',
    description: 'Report the current focused window/activity from dumpsys window.',
    inputSchema: { type: 'object', properties: {}, additionalProperties: false },
    run: phoneForeground,
  },
];

function toolByName(name) {
  return TOOLS.find((tool) => tool.name === name);
}

async function callTool(name, args) {
  const tool = toolByName(name);
  if (!tool) throw new Error(`unknown tool: ${name}`);
  return tool.run(args || {});
}

function send(message) {
  process.stdout.write(`${JSON.stringify(message)}\n`);
}

async function handle(message) {
  if (!message || message.jsonrpc !== '2.0' || typeof message.method !== 'string') return;
  const id = message.id;
  const isNotification = id === undefined || id === null;
  const reply = (result) => {
    if (!isNotification) send({ jsonrpc: '2.0', id, result });
  };
  const error = (code, messageText, data) => {
    if (!isNotification) send({ jsonrpc: '2.0', id, error: { code, message: messageText, ...(data === undefined ? {} : { data }) } });
  };

  try {
    switch (message.method) {
      case 'initialize':
        reply({
          protocolVersion: message.params?.protocolVersion || '2025-06-18',
          capabilities: { tools: { listChanged: false } },
          serverInfo: { name: SERVER_NAME, version: SERVER_VERSION },
        });
        return;
      case 'notifications/initialized':
      case 'notifications/cancelled':
        return;
      case 'ping':
        reply({});
        return;
      case 'tools/list':
        reply({ tools: TOOLS.map(({ name, description, inputSchema }) => ({ name, description, inputSchema })) });
        return;
      case 'tools/call': {
        const name = message.params?.name;
        const result = await callTool(name, message.params?.arguments);
        reply(result);
        return;
      }
      default:
        error(-32601, `method not found: ${message.method}`);
    }
  } catch (err) {
    const messageText = err instanceof Error ? err.message : String(err);
    if (message.method === 'tools/call') {
      reply(failure(messageText));
    } else {
      error(-32603, messageText);
    }
  }
}

const rl = createInterface({ input: process.stdin, crlfDelay: Infinity });
rl.on('line', (line) => {
  const trimmed = line.trim();
  if (!trimmed) return;
  let parsed;
  try {
    parsed = JSON.parse(trimmed);
  } catch {
    return;
  }
  void handle(parsed);
});

process.on('SIGTERM', () => process.exit(0));
process.on('SIGINT', () => process.exit(0));
void ensureTmp().catch(() => {});
