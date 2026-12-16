// In local-api-test: env -i "$PREFIX/bin/node" native-approval.cjs
// The preload synthesizes provider bytes, never tool effects.
'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const prefix = '/data/data/com.termux/files/usr';
const engine = path.join(prefix, 'lib/dsh-termux');
const model = 'deepseek-flash';
const content = 'Termux offline approval fixture\n';
const argsFor = name => ({file_path: `${name}.txt`, content, sandbox_permissions: 'workspace-write',
  justification: 'Create this synthetic fixture only.'});

if (require.main !== module) {
  // Inbound loopback HTTP/WS is the owner transport. No outbound connection is needed.
  require('node:net').Socket.prototype.connect = () => { throw Error('offline'); };
  let step = 0;
  globalThis.fetch = async (url, init) => {
    if (String(url) === 'https://api.deepseek.com/models' && (init?.method ?? 'GET') === 'GET')
      return Response.json({data: [{id: model, api_capabilities: {anthropic_messages: {}}}]});
    assert.equal(String(url), 'https://api.deepseek.com/anthropic/v1/messages');
    assert.equal(init.method, 'POST');
    const body = JSON.parse(init.body);
    assert.equal(body.model, model);
    assert.ok(step < 4);
    const name = step < 2 ? 'deny' : 'allow', summary = step % 2 === 1;
    const id = `fixture-${name}`;
    if (!summary) {
      assert.deepEqual(body.tools.map(t => t.name), ['write']);
      assert.ok(body.messages.some(m => m.role === 'user' && m.content?.some?.(b => b.text === `fixture ${name}`)));
    } else {
      assert.ok(body.messages.some(m => m.content?.some?.(b => b.type === 'tool_result' && b.tool_use_id === id)));
    }
    step++;
    const block = summary ? {type: 'text', text: 'Finished.'} : {type: 'tool_use', id, name: 'write', input: {}};
    const frames = [{type: 'message_start', message: {usage: {}}},
      {type: 'content_block_start', index: 0, content_block: block},
      ...summary ? [] : [{type: 'content_block_delta', index: 0, delta: {type: 'input_json_delta', partial_json: JSON.stringify(argsFor(name))}}],
      {type: 'content_block_stop', index: 0}, {type: 'message_delta', delta: {stop_reason: summary ? 'end_turn' : 'tool_use'}},
      {type: 'message_stop'}];
    return new Response(frames.map(f => `event: ${f.type}\ndata: ${JSON.stringify(f)}\n\n`).join(''),
      {headers: {'content-type': 'text/event-stream'}});
  };
} else {
  const {spawn} = require('node:child_process');
  const {once} = require('node:events');
  const {randomUUID} = require('node:crypto');
  const {setTimeout: sleep} = require('node:timers/promises');
  let stage = 'setup';

  (async () => {
    assert.equal(process.argv.length, 2);
    const home = fs.mkdtempSync(path.join(prefix, 'tmp/native-approval-'));
    let child, closed, socket, watchdog;
    try {
      const cwd = path.join(home, 'workspace'), tmp = path.join(home, 'tmp');
      fs.mkdirSync(cwd); fs.mkdirSync(tmp);
      const guard = path.join(home, 'provider.cjs'), patch = path.join(home, 'smoke.yml');
      fs.copyFileSync(__filename, guard);
      fs.copyFileSync(path.join(__dirname, 'assets/v11.yml'), patch);
      stage = 'boot';
      child = spawn(path.join(prefix, 'bin/setpriv'), ['--pdeathsig', 'KILL', path.join(prefix, 'bin/node'), '--no-global-search-paths',
        '--require', guard, path.join(engine, 'lib/bin.js'), '--profile', 'web', '--patch', patch,
        '--host', '127.0.0.1', '--port', '0', '--no-open'], {
        cwd, stdio: ['pipe', 'pipe', 'pipe'], env: {HOME: home, TMPDIR: tmp, DSH_HOME: path.join(home, '.dsh'),
          PATH: path.join(prefix, 'bin'), SHELL: path.join(prefix, 'bin/bash'), DSH_TELEMETRY_DISABLED: '1', DSH_AGENTS_HOME: path.join(home, 'agents'),
          DEEPSEEK_API_KEY: 'offline-fixture-not-a-key'},
      });
      closed = once(child, 'close'); closed.catch(() => {});
      child.stderr.resume();
      watchdog = setTimeout(() => child.kill('SIGKILL'), 130000);
      const lines = require('node:readline').createInterface({input: child.stdout});
      let base, cookie;
      for await (const line of lines) {
        const m = /^dsh web: (http:\/\/127\.0\.0\.1:[1-9]\d{0,4})\/\?token=([\w-]{43})$/.exec(line);
        if (!m) continue;
        base = m[1];
        const login = await fetch(`${base}/?token=${m[2]}`, {redirect: 'manual', signal: AbortSignal.timeout(5000)});
        assert.equal(login.status, 303);
        cookie = login.headers.get('set-cookie').split(';')[0];
        break;
      }
      if (!cookie) console.error('startup exit:', await closed);
      assert.ok(cookie); child.stdout.resume();
      async function rpc(method, args) {
        const rpcId = randomUUID();
        const r = await fetch(`${base}/api/${method}`, {method: 'POST', redirect: 'error',
          headers: {cookie, 'content-type': 'application/json'}, signal: AbortSignal.timeout(8000),
          body: JSON.stringify({type: 'client-request', rpcId, method, payload: {args}})});
        assert.equal(r.status, 200);
        const b = await r.json();
        if (!b.result.ok && /^[a-z-]+\/[a-z-]+$/.test(b.result.error?.code)) console.error('rpc error:', b.result.error.code);
        assert.ok(b.rpcId === rpcId && b.type === 'server-response' && b.result.ok === true, method);
        return b.result.value;
      }
      stage = 'owner events';
      socket = new WebSocket(base.replace('http:', 'ws:') + '/api/remote.mux', {headers: {cookie}});
      const queue = [], streamId = randomUUID();
      socket.onmessage = e => queue.push(JSON.parse(e.data));
      await once(socket, 'open');
      socket.send(JSON.stringify({type: 'open', streamId, endpoint: '$events', payload: {args: {}}}));
      async function next() {
        for (let i = 0; !queue.length && i < 250; i++) await sleep(40);
        const frame = queue.shift();
        assert.ok(frame?.type === 'item' && frame.streamId === streamId);
        return frame.value;
      }
      const ready = await next(); assert.equal(ready.type, 'ready');
      for (const name of ['deny', 'allow']) {
        stage = `${name}: create`;
        assert.deepEqual(fs.readdirSync(cwd), []);
        const {sessionId, agentPreset} = await rpc('session/create', {request: {cwd, agentPreset: 'smoke'}});
        assert.equal(agentPreset, 'smoke'); assert.ok(sessionId);
        const request = (method, fields) => rpc(`session/${method}`, {request: {sessionId, ...fields}});
        const page = async () => (await rpc('session/page', {request: {address: {kind: 'session', sessionId}, maxMessages: 100}})).records.map(r => r.event);
        stage = `${name}: model`;
        const sel = await request('selectModel', {provider: 'deepseek-official', model, reasoningEffort: 'off'});
        assert.equal(sel.selected.model, model);
        const start = (await page()).at(-1).seq;
        const events = async () => (await page()).filter(e => e.seq > start);
        stage = `${name}: approval request`;
        await request('prompt', {requestId: randomUUID(), mode: 'queue', content: [{type: 'text', text: `fixture ${name}`}]});
        let frame;
        do { frame = await next(); } while (frame.type === 'emit');
        const callId = `fixture-${name}`;
        assert.ok(frame.type === 'waterfall' && frame.event === 'approval/request' && frame.agentId === sessionId);
        assert.ok(frame.request.callId === callId && frame.request.toolName === 'write');
        stage = `${name}: pending`;
        const before = await events();
        const calls = before.filter(e => e.type === 'tool/call');
        assert.equal(calls.length, 1);
        assert.ok(calls[0].data.callId === callId && calls[0].data.name === 'write');
        assert.deepEqual(JSON.parse(calls[0].data.arguments), argsFor(name));
        const asks = before.filter(e => e.type === 'approval/asked');
        assert.equal(asks.length, 1); assert.equal(asks[0].data.callId, callId);
        assert.deepEqual(fs.readdirSync(cwd), []);
        if (name === 'deny') await sleep(61000);
        assert.ok(!(await events()).some(e => ['approval/decided', 'tool/result', 'turn/end'].includes(e.type)));
        assert.deepEqual(fs.readdirSync(cwd), []);
        const outcome = name === 'deny' ? 'rejected' : 'allowed-once';
        stage = `${name}: decision`;
        await rpc('$events/result', {clientId: ready.clientId, eventId: frame.eventId, outcome: {kind: 'result', value: outcome}});
        let after;
        for (let i = 0; i < 100; i++) {
          after = await events();
          if (after.some(e => e.type === 'turn/end')) break;
          await sleep(100);
        }
        assert.deepEqual(after.filter(e => e.type === 'turn/end').map(e => e.data.reason.kind), ['completed']);
        assert.deepEqual(after.filter(e => e.type === 'approval/decided').map(e => e.data), [{id: asks[0].data.id, outcome}]);
        assert.equal(after.filter(e => e.type === 'tool/call').length, 1);
        const results = after.filter(e => e.type === 'tool/result');
        assert.equal(results.length, 1); assert.equal(results[0].data.message.toolCallId, callId);
        assert.equal(Boolean(results[0].data.message.isError), name === 'deny');
        if (name === 'deny') assert.match(JSON.stringify(results[0].data), /SANDBOX_ESCALATION_REJECTED|the user rejected escalating/);
        stage = `${name}: disk`;
        assert.deepEqual(fs.readdirSync(cwd), name === 'deny' ? [] : ['allow.txt']);
        if (name === 'allow') {
          const file = path.join(cwd, 'allow.txt');
          assert.ok(fs.lstatSync(file).isFile()); assert.deepEqual(fs.readFileSync(file), Buffer.from(content));
        }
      }
    } finally {
      clearTimeout(watchdog); socket?.close();
      try {
        if (child) {
          const kill = setTimeout(() => child.kill('SIGKILL'), 4000);
          try { child.kill('SIGTERM'); await closed; } finally { clearTimeout(kill); }
        }
      }
      finally { fs.rmSync(home, {recursive: true, force: true}); }
    }
  })().then(() => console.log(`PASS native DSH: pending 61s; rejected -> empty; allowed-once -> only allow.txt (${Buffer.byteLength(content)} exact bytes); cleaned`), e => {
    console.error(`FAIL ${stage} (${e.code ?? e.name}, ${e.stack?.match(/native-approval\.cjs:(\d+)/)?.[1] ?? 'unknown'})`);
    process.exitCode = 1;
  });
}
