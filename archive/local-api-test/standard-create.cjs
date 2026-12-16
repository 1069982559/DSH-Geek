// Standalone backend regression. As a child preload, deny fetch before engine startup.
if (require.main !== module) {
  globalThis.fetch = async () => { throw Error('offline fixture'); };
} else {
  const fs = require('node:fs'), path = require('node:path'), os = require('node:os');
  const { spawn } = require('node:child_process');
  const { once } = require('node:events');
  const { randomUUID } = require('node:crypto');
  const assert = require('node:assert/strict');
  let stage = 'inputs';

  (async () => {
    assert.equal(process.argv.length, 3);
    const engine = fs.realpathSync(process.argv[2]);
    const lib = path.dirname(process.execPath);
    const home = fs.mkdtempSync(path.join(os.tmpdir(), 'standard-create-'));
    let child, closed, timer;
    try {
      const dir = name => fs.mkdtempSync(path.join(home, name));
      const cwd = dir('workspace-');
      stage = 'engine_start';
      child = spawn(process.execPath, ['--use-bundled-ca', '--require', __filename,
        '--require', path.join(engine, 'owner.cjs'), path.join(engine, 'lib/bin.js'),
        'web', '--patch', path.join(engine, 'workbench.yml'), '--host', '127.0.0.1', '--port', '0', '--no-open'], {
        cwd, stdio: ['pipe', 'pipe', 'ignore'], env: {HOME: home, DSH_HOME: path.join(home, '.dsh'),
          TMPDIR: dir('tmp-'), DSH_TELEMETRY_DISABLED: '1', DSH_GEEK_RUNTIME_ROOT: engine,
          LD_LIBRARY_PATH: lib, PATH: path.join(engine, 'bin') + ':/system/bin', SHELL: path.join(lib, 'libdshbash.so')},
      });
      closed = once(child, 'close');
      // Install the listener before waiting for stdout, including on spawn failure.
      closed.catch(() => {});
      timer = setTimeout(() => child.kill('SIGKILL'), 60000);
      let origin, cookie;
      for await (const line of require('node:readline').createInterface({input: child.stdout})) {
        const m = /^(?:dsh web: )(http:\/\/127\.0\.0\.1:[1-9]\d{0,4})\/\?token=([\w-]{43})$/.exec(line);
        if (!m) continue;
        origin = m[1];
        const login = await fetch(`${origin}/?token=${m[2]}`, {redirect: 'manual', signal: AbortSignal.timeout(10000)});
        assert.equal(login.status, 303);
        assert.equal(login.headers.get('location'), './');
        cookie = login.headers.get('set-cookie').split(';')[0];
        assert.match(cookie, /^dsh-auth-[\w-]+=v1\.[\w-]+\.[\w-]+$/);
        break;
      }
      assert.ok(cookie);
      child.stdout.resume();
      async function rpc(method, request) {
        const rpcId = randomUUID();
        const response = await fetch(`${origin}/api/${method}`, {method: 'POST', redirect: 'error',
          headers: {cookie, 'content-type': 'application/json'}, signal: AbortSignal.timeout(10000),
          body: JSON.stringify({type: 'client-request', rpcId, method, payload: {args: {request}}})});
        assert.equal(response.status, 200);
        const b = await response.json();
        assert.ok(b.rpcId === rpcId && b.type === 'server-response' && b.result.ok === true);
        return b.result.value;
      }
      stage = 'workspace_register';
      const {workspace} = await rpc('workspace/create', {path: cwd});
      assert.ok(workspace.path === cwd && typeof workspace.workspaceId === 'string' && workspace.workspaceId);
      const ids = new Set();
      for (const [label, request] of [['workspace', {workspaceId: workspace.workspaceId}],
        ['cwd', {cwd: dir('cwd-')}], ['explicit', {cwd: dir('preset-'), agentPreset: 'standard'}]]) {
        stage = label + '_create';
        const {sessionId, agentPreset} = await rpc('session/create', request);
        assert.ok(typeof sessionId === 'string' && sessionId && !ids.has(sessionId));
        ids.add(sessionId);
        assert.equal(agentPreset, 'standard');
      }
    } finally {
      clearTimeout(timer);
      try {
        if (child) {
          child.stdin.end();
          const kill = setTimeout(() => child.kill('SIGKILL'), 2500);
          try { await closed; } finally { clearTimeout(kill); }
        }
      } finally { fs.rmSync(home, {recursive: true, force: true}); }
    }
  })().then(() => console.log('PASS standard_create'), () => {
    console.error('FAIL ' + stage);
    process.exitCode = 1;
  });
}
