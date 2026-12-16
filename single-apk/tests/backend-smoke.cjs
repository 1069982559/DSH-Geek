// Run as the disposable guest's Termux UID; no model or provider key is used.
'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');
const net = require('node:net');
const { spawn } = require('node:child_process');
const { once } = require('node:events');
const { createHash, randomUUID } = require('node:crypto');
const { setTimeout: sleep } = require('node:timers/promises');

const files = '/data/data/com.termux/files';
const prefix = `${files}/usr`;
const hash = bytes => createHash('sha256').update(bytes).digest('hex');
let stage = 'configuration';
let failed = false;
const pass = name => console.log(`PASS ${name}`);
const check = async (name, run) => {
  stage = name;
  try { await run(); pass(name); } catch (error) {
    failed = true;
    const line = error.stack?.match(/backend-smoke\.cjs:(\d+)/)?.[1] ?? '?';
    console.log(`FAIL ${name} (${line})`);
  }
};

async function main() {
  assert(process.getuid() >= 10000 && fs.statSync(files).uid === process.getuid());
  assert(fs.realpathSync(process.execPath) === `${prefix}/bin/node`);
  assert.equal(process.argv.length, 4);
  const code = fs.readFileSync(process.argv[2], 'utf8');
  assert.match(process.argv[3], /^[a-f0-9]{64}$/);
  assert.equal(hash(code), process.argv[3]);
  const home = fs.mkdtempSync(`${files}/dsh-backend-smoke-`);
  const server = net.createServer();
  let socket, child, exited;
  const ws = new Set();
  try {
    stage = 'packaged helper handshake';
    server.listen(0, '127.0.0.1');
    await once(server, 'listening');
    const peer = randomUUID(), proof = randomUUID();
    const incoming = once(server, 'connection', { signal: AbortSignal.timeout(10000) });
    child = spawn(`${prefix}/bin/setpriv`, ['--pdeathsig', 'TERM', process.execPath, '-e', code,
      String(server.address().port), peer, proof], { cwd: home, stdio: 'ignore', env: {
      HOME: home, PREFIX: prefix, TMPDIR: home, PATH: `${prefix}/bin:/system/bin`, SHELL: `${prefix}/bin/bash`,
    } });
    exited = once(child, 'exit');
    [socket] = await incoming;
    socket.setTimeout(95000, () => socket.destroy());
    let buf = '', verified = false, ready;
    for await (const chunk of socket.iterator({ destroyOnReturn: false })) {
      buf += chunk.toString('ascii');
      if (!verified && buf.length >= 36) {
        assert.equal(buf.slice(0, 36), peer);
        buf = buf.slice(36); verified = true; socket.write(proof);
      }
      assert(buf.length <= 100);
      if ((ready = /^READY ([1-9]\d{0,4}) ([A-Za-z0-9_-]{43})\n$/.exec(buf))) break;
    }
    assert(verified && ready && +ready[1] <= 65535);
    socket.setTimeout(0);
    pass(stage);

    stage = 'loopback authentication';
    const base = `http://127.0.0.1:${ready[1]}`;
    let cookie;
    const req = (path, { body, media, authenticated = true } = {}) => fetch(base + path, {
      method: body === undefined ? 'GET' : 'POST', body, redirect: 'manual', signal: AbortSignal.timeout(12000),
      headers: { ...(media ? { 'content-type': media } : {}), ...(cookie && authenticated ? { cookie } : {}) },
    });
    const rpcWire = (method, args, rpcId) => ({ body: JSON.stringify({
      type: 'client-request', rpcId, method, payload: { args },
    }), media: 'application/json' });
    const rpc = async (method, args = {}, expectError = false) => {
      const id = randomUUID();
      const r = await req(`/api/${method}`, rpcWire(method, args, id));
      assert.equal(r.status, 200);
      const j = await r.json();
      assert.equal(j.type, 'server-response');
      assert.equal(j.rpcId, id);
      assert.equal(j.result.ok, !expectError);
      return expectError ? j.result.error : j.result.value;
    };
    assert.equal((await req('/')).status, 401);
    const anon = await req('/api/session/list', rpcWire('session/list', { _request: {} }, randomUUID()));
    assert([401, 403].includes(anon.status));
    const login = await req('/?token=' + ready[2]);
    assert.equal(login.status, 303);
    assert.equal(login.headers.get('location'), './');
    cookie = login.headers.get('set-cookie').split(';')[0];
    assert(cookie.startsWith('dsh-auth-'));
    pass(stage);

    const cwd = `${home}/.local/share/dsh-geek/root/workspace/fixture`;
    fs.mkdirSync(cwd);
    fs.writeFileSync(`${cwd}/control.txt`, 'workspace read control');
    let session, workspaceId;
    const request = fields => ({ request: fields });
    const list = () => rpc('session/list', { _request: {} });
    const page = () => rpc('session/page', request({ address: { kind: 'session', sessionId: session }, maxMessages: 10 }));
    await check('session create and list', async () => {
      assert.deepEqual((await list()).items, []);
      const row = await rpc('session/create', request({ cwd, agentPreset: 'standard' }));
      session = row.sessionId;
      assert(session && (await list()).items.some(x => x.sessionId === session && x.cwd === cwd && x.blank));
    });
    assert(session);
    await check('session history and rename', async () => {
      assert(Array.isArray((await page()).records));
      assert.equal((await rpc('session/rename', request({ sessionId: session, title: 'Synthetic backend smoke' }))).title,
        'Synthetic backend smoke');
      const updated = await page();
      assert(updated.records.some(x => x.event?.type === 'session/title' &&
        x.event.data?.title === 'Synthetic backend smoke'));
    });
    await check('session state', async () => {
      assert(await rpc('session/state', request({ sessionId: session })));
    });
    await check('archive and unarchive', async () => {
      const args = request({ sessionId: session });
      assert((await rpc('workspace/archiveSession', args)).archivedSessionIds.includes(session));
      assert(!(await rpc('workspace/unarchiveSession', args)).archivedSessionIds.includes(session));
    });
    await check('workspace registry create rename delete', async () => {
      const dir = `${cwd}/registered`;
      fs.mkdirSync(dir);
      const r = await rpc('workspace/create', request({ path: dir }));
      assert(r.created && r.workspace.path === dir);
      workspaceId = r.workspace.workspaceId;
      assert(workspaceId);
      const renamed = await rpc('workspace/rename', request({ workspaceId, title: 'Synthetic workspace' }));
      assert.equal(renamed.workspace.title, 'Synthetic workspace');
      const grouped = await rpc('session/create', request({ workspaceId, agentPreset: 'standard' }));
      assert((await list()).items.some(x => x.sessionId === grouped.sessionId && x.cwd === dir));
      await rpc('workspace/delete', request({ workspaceId }));
      assert(fs.statSync(dir).isDirectory());
      assert((await list()).items.some(x => x.sessionId === grouped.sessionId));
    });
    await check('workspace listing and exact text read', async () => {
      const args = { workspaceFileScopeId: session, path: '.' };
      const r = await rpc('workspaceFiles/list', args);
      assert(!r.truncated && r.entries.some(x => x.name === 'control.txt'));
      const read = await rpc('workspaceFiles/read', { ...args, path: 'control.txt', range: { offset: 1, limit: 1 } });
      assert.equal(read.absolutePath, `${cwd}/control.txt`);
      assert.equal(read.text, 'workspace read control');
    });
    await check('directory picker creates and lists a fixture directory', async () => {
      const name = 'picker-fixture';
      assert.equal(await rpc('directoryPicker/createDirectory', { path: cwd, name }), `${cwd}/${name}`);
      assert(fs.statSync(`${cwd}/${name}`).isDirectory());
      const r = await rpc('directoryPicker/list', { path: cwd });
      assert(JSON.stringify(r).includes(name));
    });
    await check('unary provider settings and plugin inventory', async () => {
      for (const method of ['llm/listProviders', 'pluginManager/listPlugins', 'pluginManager/listBundles'])
        assert(Array.isArray(await rpc(method)));
      assert((await rpc('settings/describe')) && Array.isArray((await rpc('pluginInventory/list')).entries));
      const permissions = await rpc('permissionPresets/catalog');
      assert(permissions.options.length && typeof permissions.defaultPreset === 'string');
    });
    await check('synthetic credential set describe unset', async () => {
      const ref = 'DSH_BACKEND_SMOKE_TEST_VALUE';
      const describe = async () => (await rpc('credentials/describe', { refs: [ref] }))[ref];
      const value = 'synthetic-not-a-provider-key';
      assert(!(await describe()).configured && (await describe()).writable);
      try {
        await rpc('credentials/set', { ref, value });
        const status = await describe();
        assert(status.configured && !JSON.stringify(status).includes(value));
      } finally { await rpc('credentials/unset', { ref }); }
      assert(!(await describe()).configured);
    });

    await check('binary and base64 attachment bytes; dedup and corruption denial', async () => {
      const content = Buffer.from(Array.from({ length: 256 }, (_, i) => i));
      const bin = (name, bytes) => req('/api/session/uploadFileBinary?' + new URLSearchParams({ sessionId: session, name }),
        { body: bytes, media: 'application/octet-stream' });
      const root = `${home}/.local/share/dsh-geek/engine/attachments/v1`;
      const initial = fs.readdirSync(cwd);
      for (const [name, bytes] of [['binary.bin', content], ['inline.bin', Buffer.from(content).reverse()]]) {
        const d = hash(bytes);
        const obj = `${root}/file-objects/${d.slice(0, 2)}/${d}`;
        const saved = `${root}/files/${d.slice(0, 2)}/${d}/${name}`;
        let value;
        if (name === 'binary.bin') {
          const r = await bin(name, bytes);
          assert.equal(r.status, 200);
          const j = await r.json();
          assert(j.ok); value = j.value;
        } else {
          value = await rpc('fileUploads/upload', { agentId: session, request: { name, data: bytes.toString('base64') } });
        }
        assert(value.receiptId);
        assert.deepEqual(value.file, { attachmentId: 'sha256:' + d, name, bytes: bytes.length });
        for (const p of [obj, saved]) {
          assert.deepEqual(fs.readFileSync(p), bytes);
          assert.equal(fs.statSync(p).mode & 0o777, 0o400);
        }
        const inodes = [obj, saved].map(p => fs.statSync(p).ino);
        assert((await (await bin(name, bytes)).json()).ok);
        assert.deepEqual([obj, saved].map(p => fs.statSync(p).ino), inodes);
        fs.chmodSync(obj, 0o600);
        fs.writeFileSync(obj, 'damaged fixture');
        const rejected = await (await bin(name, bytes)).json();
        assert(!rejected.ok && rejected.error.details.reason === 'ATTACHMENT_CORRUPT');
        assert.equal(fs.readFileSync(obj, 'utf8'), 'damaged fixture');
        assert.deepEqual(fs.readFileSync(saved), bytes);
      }
      assert.deepEqual(fs.readdirSync(cwd), initial);
      assert(!fs.readdirSync(root, { recursive: true }).some(p => p.includes('.publish-')));
    });
    await check('stock route boundaries', async () => {
      const remoteUpload = await req('/api/workspace.upload.open', rpcWire('workspace.upload.open', {}, randomUUID()));
      assert.equal(remoteUpload.status, 404);
      const bridge = await req('/dsh-geek/v1/capabilities');
      assert([200, 404].includes(bridge.status));
      if (bridge.status === 200) assert(!(bridge.headers.get('content-type') ?? '').includes('application/json'));
    });
    await check('image upload and normalized image readback', async () => {
      const png = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAQAAAAECAYAAACp8Z5+AAAAEklEQVR4nGPwTt/yHxkzkC4AAAPnJlH/osXzAAAAAElFTkSuQmCC', 'base64');
      const query = new URLSearchParams({ sessionId: session, name: 'pixel.png', mediaType: 'image/png' });
      const result = await req('/api/session/uploadFileBinary?' + query, { body: png, media: 'application/octet-stream' });
      assert.equal(result.status, 200);
      const j = await result.json();
      if (!j.ok) {
        const code = j.error?.code;
        const reason = j.error?.details?.reason;
        if (/^[a-z-]+\/[a-z-]+$/.test(code ?? '')) console.log(`FAIL image rpc code ${code}`);
        if (/^[A-Z_]+$/.test(reason ?? '')) console.log(`FAIL image storage reason ${reason}`);
      }
      assert(j.ok && j.value?.receiptId && j.value?.image?.attachmentId);
      const r = await rpc('session/attachment', request({ sessionId: session, attachment: j.value.image }));
      const data = Buffer.from(r.data, 'base64');
      const digest = hash(data);
      assert.equal(j.value.image.attachmentId, `sha256:${digest}`);
      assert.equal(j.value.image.bytes, data.length);
      assert.equal(j.value.image.width, 4);
      assert.equal(j.value.image.height, 4);
      const stored = `${home}/.local/share/dsh-geek/engine/attachments/v1/objects/${digest.slice(0, 2)}/${digest}`;
      assert.deepEqual(fs.readFileSync(stored), data);
      assert.equal(fs.statSync(stored).mode & 0o777, 0o400);
    });

    const mux = async () => {
      const w = new WebSocket(base.replace('http:', 'ws:') + '/api/remote.mux', { headers: { cookie } });
      ws.add(w);
      const queue = [];
      w.addEventListener('message', e => queue.push(JSON.parse(e.data)));
      for (let i = 0; i < 100 && w.readyState === WebSocket.CONNECTING; i++) await sleep(50);
      assert.equal(w.readyState, WebSocket.OPEN);
      return { w, stream: async (endpoint, args) => {
        const streamId = randomUUID();
        w.send(JSON.stringify({ type: 'open', streamId, endpoint, payload: { args } }));
        for (let i = 0; i < 180; i++) {
          const f = queue.find(x => x.streamId === streamId);
          if (f) { assert.equal(f.type, 'item'); return f.value; }
          await sleep(50);
        }
        throw new Error('missing stream frame');
      } };
    };
    await check('authenticated mux workspace and session baselines after reconnect', async () => {
      for (let i = 0; i < 2; i++) {
        const client = await mux();
        assert.equal((await client.stream('$events', {})).type, 'ready');
        assert.equal((await client.stream('workspace/follow', {})).type, 'baseline');
        const follow = await client.stream('session/follow', request({ address: { kind: 'session', sessionId: session } }));
        assert(['snapshot', 'baseline'].includes(follow.type));
        client.w.close();
      }
    });
  } finally {
    for (const w of ws) w.close();
    socket?.destroy(); server.close();
    if (child) {
      if (!socket) child.kill('SIGTERM');
      const timer = setTimeout(() => child.kill('SIGKILL'), 10000);
      try {
        const [rc] = await exited;
        assert.equal(rc, 0);
        pass('helper shutdown');
      } finally { clearTimeout(timer); fs.rmSync(home, { recursive: true, force: true }); }
    } else fs.rmSync(home, { recursive: true, force: true });
  }
  if (failed) process.exitCode = 1;
}

main().catch(error => {
  const line = error.stack?.match(/backend-smoke\.cjs:(\d+)/)?.[1] ?? '?';
  console.error(`FATAL ${stage} (${line})`);
  process.exitCode = 1;
});
