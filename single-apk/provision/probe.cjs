// Run with Termux Node. Argument: assets/termux-engine.js from the installed APK.
const fs = require('node:fs');
const net = require('node:net');
const crypto = require('node:crypto');
const { spawn } = require('node:child_process');
const { once } = require('node:events');
const assert = require('node:assert/strict');

async function test() {
  const { PREFIX } = process.env;
  assert.equal(process.getuid(), 10116);
  assert.equal(PREFIX, '/data/data/com.termux/files/usr');
  const code = fs.readFileSync(process.argv[2], 'utf8');
  assert.equal(crypto.createHash('sha256').update(code).digest('hex'), '8db2f941e1c91b31bd6f9216a7bd58c2da0d77ed2e33d589d2564fe6987b04da');
  const home = fs.mkdtempSync(PREFIX + '/tmp/dsh-core-');
  const server = net.createServer();
  const peer = crypto.randomUUID(), proof = crypto.randomUUID();
  let helper, socket, exited;
  try {
    server.listen(0, '127.0.0.1');
    await once(server, 'listening');
    const connected = once(server, 'connection', { signal: AbortSignal.timeout(10000) });
    helper = spawn(process.execPath, ['-e', code, String(server.address().port), peer, proof], {
      env: { HOME: home, TMPDIR: home, PATH: PREFIX + '/bin:/system/bin' }, stdio: 'ignore'
    });
    exited = once(helper, 'exit');
    [socket] = await connected;
    socket.setTimeout(95000, () => socket.destroy());
    let buf = '', verified = false, ready;
    for await (const chunk of socket.iterator({ destroyOnReturn: false })) {
      buf += chunk.toString('ascii');
      if (!verified && buf.length >= 36) {
        if (buf.slice(0, 36) !== peer) throw Error();
        buf = buf.slice(36); verified = true; socket.write(proof);
      }
      if (buf.length > 100) throw Error();
      if ((ready = /^READY ([1-9]\d{0,4}) ([A-Za-z0-9_-]{43})\n$/.exec(buf))) break;
    }
    if (!ready || +ready[1] > 65535) throw Error();
    const base = `http://127.0.0.1:${ready[1]}`;
    const req = (path, options) => fetch(base + path, { redirect: 'manual', signal: AbortSignal.timeout(10000), ...options });
    const anon = await req('/');
    assert.equal(anon.status, 401);
    const login = await req('/?token=' + ready[2]);
    assert.equal(login.status, 303);
    if (login.headers.get('location') !== './') throw Error();
    const rpcId = crypto.randomUUID();
    const res = await req('/api/session/list', { method: 'POST', headers: {
      Cookie: login.headers.get('set-cookie').split(';')[0], 'Content-Type': 'application/json'
    }, body: JSON.stringify({ type: 'client-request', method: 'session/list', rpcId, payload: { args: { _request: {} } } }) });
    assert.equal(res.status, 200);
    const reply = await res.json();
    if (reply.rpcId !== rpcId || reply.result?.ok !== true) throw Error();
    console.log('anonymous_http=401 login_http=303 session_list_http=200 rpc_ok=true');
  } finally {
    socket?.destroy(); server.close();
    if (helper) {
      const timer = setTimeout(() => helper.kill('SIGKILL'), 10000);
      if (!socket) helper.kill('SIGTERM');
      const [rc] = await exited;
      clearTimeout(timer);
      fs.rmSync(home, { recursive: true, force: true });
      assert.equal(rc, 0);
      console.log('helper_exit_rc=0');
    } else fs.rmSync(home, { recursive: true, force: true });
  }
}
test().catch(() => { console.error('core_probe_failed'); process.exitCode = 1; });
