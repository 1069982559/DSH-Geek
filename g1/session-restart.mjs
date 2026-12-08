import assert from 'node:assert/strict';
import { readFile, readdir, realpath, stat } from 'node:fs/promises';
import { join, resolve } from 'node:path';

const [stage, dir, id] = process.argv.slice(2);
const tag = `session-restart stage=${stage} pid=${process.pid}`;
try {
  assert(process.argv.length === 5 && ['write', 'read'].includes(stage),
    'usage: node session-restart.mjs write|read <absolute fixture dir> <uuid-v4>');
  assert.match(id, /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i);
  const app = dir.match(/^(\/data\/(?:data|user(?:_de)?\/\d+)\/([\w.]+)\/files)\/(.+)$/);
  assert(app && app[2] !== 'com.termux' && dir === resolve(dir) && !dir.split('/').includes('.dsh'),
    'expected a dedicated APK filesDir descendant');
  const root = await realpath(dir);
  assert.equal(root, join(await realpath(app[1]), app[3]), 'symlink in fixture path');
  assert.equal((await stat(root)).uid, process.getuid(), 'fixture must belong to caller');
  if (stage === 'write') assert.deepEqual(await readdir(root), [], 'write fixture must be empty');
  else for (const entry of await readdir(root, { recursive: true, withFileTypes: true })) {
    assert(entry.isFile() || entry.isDirectory(), 'unexpected link or special file in fixture');
  }

  process.env.HOME = root;
  process.env.DSH_HOME = join(root, '.dsh');
  const { Context } = await import('@deepseek-ai/cordis');
  const { SESSION_FORMAT_VERSION: version } = await import('@deepseek-ai/dsh-session');
  const jsonl = await import('@deepseek-ai/dsh-session-persistence-jsonl');
  const ctx = new Context();
  const plugin = ctx.plugin(jsonl, { root, compression: 'none' });
  try {
    await plugin.await();
    const store = ctx.sessionPersistence;
    if (stage === 'read') {
      const records = await store.list();
      assert.deepEqual(records.map(r => r.header.id), [id], 'session not discovered');
      assert.equal(records[0].location.kind, 'jsonl');
    }
    const handle = stage === 'read' ? await store.open(id, 'read') : await store.create({
      version, id, createdAt: Date.now(), isSeeded: false, delegationDepth: 0,
    });
    try {
      assert.equal(handle.header.id, id);
      const event = { type: 'session/title', seq: 0, time: handle.header.createdAt,
        data: { title: `restart:${id}`, messageSeqs: [], source: { kind: 'user' } } };
      if (stage === 'write') {
        await handle.append([event]);
        await handle.flush();
        const { path } = store.locate(handle.header);
        assert(path.startsWith(root + '/') && await realpath(path) === path);
        const lines = (await readFile(path, 'utf8')).split('\n');
        assert.equal(lines.pop(), '', 'incomplete JSONL record');
        assert.deepEqual(lines.map(line => JSON.parse(line)), [{ type: 'session', ...handle.header }, event]);
      } else {
        assert.deepEqual((await handle.read()).events, [event], 'recovered event mismatch');
      }
    } finally {
      await handle.close();
    }
  } finally {
    await plugin.dispose();
  }
  console.log(`${tag} OK id=${id} events=1`);
} catch (error) {
  console.error(`${tag} FAIL: ${error.message}`);
  process.exitCode = 1;
}
