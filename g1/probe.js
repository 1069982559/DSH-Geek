'use strict';

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { constants } = require('node:os');

function checkPath(filename) {
  assert(!/\/com\.termux(?:\/|$)/.test(filename), `Termux private path: ${filename}`);
}

async function probe() {
  console.log(`Node ${process.version}  ${process.platform}/${process.arch}`);
  console.log(`Module ABI ${process.versions.modules}  N-API ${process.versions.napi}`);
  console.log(`Versions: ${JSON.stringify(process.versions)}`);
  const dir = fs.realpathSync(process.argv[2]);
  checkPath(dir);
  function packaged(name) {
    const real = fs.realpathSync(path.join(dir, name));
    checkPath(real);
    assert.equal(path.dirname(real), dir, `${name} outside nativeLibraryDir`);
    return real;
  }
  const exe = fs.realpathSync(process.execPath);
  console.log(`Executable: ${exe}`);
  checkPath(exe);
  assert.equal(exe, packaged('libdshnode.so'));
  function load(name) {
    const filename = packaged(name);
    const mod = { exports: {} };
    process.dlopen(mod, filename, constants.dlopen.RTLD_NOW);
    console.log(`Loaded: ${filename}`);
    return mod.exports;
  }
  assert(process.getuid() >= 10000, 'expected ordinary Android application UID');
  console.log(`Node UID: ${process.getuid()}`);
  const filesDir = fs.realpathSync(process.env.PROBE_FILES_DIR);
  assert.match(filesDir, /^\/data\/(?:data|user\/\d+)\/com\.dshtermux\/files$/);
  assert.equal(fs.statSync(filesDir).uid, process.getuid());
  console.log(`Private files directory: ${filesDir}`);
  const modules = path.join(__dirname, 'node_modules');
  {
    for (const [rel, contents] of Object.entries(loaderFiles)) {
      const file = path.join(modules, rel);
      fs.mkdirSync(path.dirname(file), { recursive: true });
      fs.writeFileSync(file, contents);
    }
    // Upstream discovers an Android adapter as its optional platform package.
    const adapter = path.join(modules, 'node-addon-require-builtin-android-arm64');
    fs.mkdirSync(adapter);
    fs.writeFileSync(path.join(adapter, 'index.js'),
      `const p = ${JSON.stringify(packaged('libdshbuiltin.so'))};\n` +
      'process.dlopen(module, p); module.exports.bindingPath = p;\n');
    const entry = require('node-addon-require-builtin');
    const info = entry.getBindingInfo();
    assert.equal(info.bindingSource, 'optional-package');
    assert.equal(info.bindingPath, packaged('libdshbuiltin.so'));
    assert.equal(info.abi, 'napi-v9');
    assert.equal(typeof entry.requireBuiltin('internal/util/types').isDate, 'function');
    console.log(`Loader: ${info.bindingSource}, ${info.abi}, internal/util/types OK`);
  }
  const flock = load('libdshflock.so');
  assert.equal(typeof flock.tryLock, 'function', 'missing tryLock export');
  try {
    const maps = fs.readFileSync('/proc/self/maps', 'utf8');
    for (const line of maps.split('\n')) checkPath(line);
    console.log('Mappings: no Termux private paths');
  } catch (err) {
    if (!['EACCES', 'EPERM', 'ENOENT'].includes(err.code)) throw err;
    console.log(`Mappings unavailable (${err.code}); checked executable and addon paths only`);
  }

  const lock = fd => new Promise(resolve => flock.tryLock(fd, resolve));
  const file = path.join(process.env.TMPDIR, 'flock.tmp');
  let owner = fs.openSync(file, 'wx+', 0o600);
  let contender;
  let linked = true;
  try {
    contender = fs.openSync(file, 'r+'); // Independent open file description, not a dup.
    fs.unlinkSync(file);
    linked = false;
    assert.equal(await lock(owner), 0, 'initial exclusive lock');
    const errno = await lock(contender);
    assert(Number.isInteger(errno) && errno > 0 &&
      [constants.errno.EAGAIN, constants.errno.EWOULDBLOCK].includes(errno),
    `contending lock: expected EAGAIN/EWOULDBLOCK, got ${errno}`);
    console.log(`Contending descriptor: errno ${errno} while owner held lock`);
    fs.closeSync(owner);
    owner = undefined;
    assert.equal(await lock(contender), 0, 'reacquire after owner close');
    console.log('Contending descriptor acquired lock after owner closed');
  } finally {
    if (owner !== undefined) fs.closeSync(owner);
    if (contender !== undefined) fs.closeSync(contender);
    if (linked) fs.unlinkSync(file);
  }

  const bash = packaged('libdshbash.so');
  const home = fs.mkdtempSync(path.join(fs.realpathSync(process.env.TMPDIR), 'bash-home-'));
  try {
    const literal = 'two words "$HOME" *';
    const child = require('node:child_process').spawnSync(bash, ['--noprofile', '--norc', '-c', `
      test "$PWD" = "$HOME" || exit 1
      printf '%s\\n' "$1"
      pwd -P
      seen=no
      while IFS= read -r line; do
        case "$line" in
          */com.termux/*|*/com.termux-*) printf 'Termux mapping: %s\\n' "$line" >&2; exit 1 ;;
          *" $BASH") seen=yes ;;
        esac
      done < /proc/self/maps
      test "$seen" = yes || exit 1
      exit 37
    `, 'probe', literal], {
      cwd: home, env: { HOME: home, PATH: '', LD_LIBRARY_PATH: dir },
      encoding: 'utf8', timeout: 5000, maxBuffer: 8192,
    });
    if (child.error) throw child.error;
    assert.equal(child.status, 37, `Bash exit ${child.status ?? child.signal}: ${child.stderr}`);
    assert.equal(child.stdout, `${literal}\n${home}\n`);
    console.log('Packaged Bash: quoting, builtins, private cwd, mappings and exit 37 OK');
  } finally {
    fs.rmdirSync(home);
  }
}

// A missing native callback must not turn an unfinished probe into exit 0.
process.exitCode = 1;
probe().then(async () => {
  console.log('PASS: packaged native runtime, addon loading and flock checks');
  const version = require('node:child_process').execFileSync(process.execPath,
    ['--max-old-space-size=64', path.join(__dirname, 'engine/cli/lib/bin.js'), '--version'],
    { timeout: 5000, maxBuffer: 8192, encoding: 'utf8' }).trim();
  assert.equal(version, '0.2.2-rc.5');
  console.log(`DSH CLI: ${version}`);
  process.exitCode = 0;
  await import('./engine/engine-smoke.mjs');
  if (process.exitCode) return;
  const id = require('node:crypto').randomUUID();
  const fixture = fs.mkdtempSync(path.join(process.env.PROBE_FILES_DIR, 'session-restart-'));
  try {
    for (const phase of ['write', 'read']) {
      const child = require('node:child_process').spawnSync(process.execPath,
        ['--max-old-space-size=64', path.join(__dirname, 'engine/session-restart.mjs'), phase, fixture, id],
        { timeout: 6000, killSignal: 'SIGKILL', encoding: 'utf8', maxBuffer: 16384 });
      if (child.error) throw child.error;
      assert.equal(child.status, 0, child.stderr || child.signal);
      assert(child.stdout.includes(`OK id=${id} events=1`));
      console.log(child.stdout.trim());
    }
    console.log('PASS: JSONL write and fresh-process recovery');
  } finally {
    fs.rmSync(fixture, { recursive: true, force: true });
  }
}).catch(err => { process.exitCode = 1; console.error(`FAIL: ${err.stack || err}`); });
