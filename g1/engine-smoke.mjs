import assert from 'node:assert/strict';
import { writeSync } from 'node:fs';

// Standalone, one-shot entry point beside the staged node_modules. No CLI or profile loader.
let stage = 'boot';
const deadline = setTimeout(() => {
  writeSync(2, `FAIL: engine smoke timed out during ${stage}\n`);
  process.exit(124);
}, 20_000);

let ctx;
let fetchAttempts = 0;
globalThis.fetch = () => {
  fetchAttempts++;
  throw new Error('network disabled in engine smoke');
};

try {
  // The adapter constructs an upload-index path even when there are no requests.
  // Bind it to the staged runtime, not an inherited user home. Nothing creates it.
  process.env.DSH_HOME = `${import.meta.dirname}/.engine-smoke`;
  const { Context } = await import('@deepseek-ai/cordis');
  const { createLaunchEnvironmentSnapshot } = await import('@deepseek-ai/dsh-launch-environment');
  ctx = new Context();
  ctx.provide('launchEnvironment', createLaunchEnvironmentSnapshot([]));

  async function mount(name, config = {}) {
    stage = `import ${name}`;
    const module = await import(`@deepseek-ai/${name}`);
    stage = `activate ${name}`;
    const fiber = await ctx.plugin(module.default ?? module, config);
    // Await also settles for a PENDING fiber. The root is ACTIVE throughout boot.
    assert.equal(fiber.state, ctx.fiber.state, `${name} inactive (requires: ${Object.keys(fiber.inject)})`);
  }

  await mount('dsh-llm');
  // rc.5 ships the transport as a library. Its first-party route plugin owns
  // registration. A non-official origin disables remote catalog discovery.
  await mount('dsh-llm-deepseek-api-key', { baseURL: 'http://127.0.0.1:1/anthropic' });
  stage = 'DeepSeek adapter metadata';
  const llm = ctx.get('llm');
  const route = 'deepseek-official';
  assert.ok(llm.listProviders().some(({ id }) => id === route), 'adapter route not registered');
  const model = await llm.resolveModelInfo(route, 'deepseek-flash');
  assert.equal(model.name, 'DeepSeek-V4.1-Flash');
  assert.equal(model.context?.contextWindow, 1048576);
  console.log(`dsh-llm-deepseek: ${route}/${model.id}, context ${model.context.contextWindow} (metadata only)`);

  await mount('dsh-subprocess-local');
  await mount('dsh-bash-local', { cwd: import.meta.dirname, maxTimeoutMs: 250, maxOutputBytes: 1024 });
  stage = 'Bash request resolution';
  const spec = ctx.get('shell').resolve({ command: ':', timeoutMs: 1000 });
  assert.equal(spec.timeoutMs, 250);
  assert.equal(spec.stdoutMaxBytes, 1024);
  assert.equal(spec.workdir, import.meta.dirname);
  console.log(`dsh-bash-local: resolved ${spec.timeoutMs} ms, ${spec.stdoutMaxBytes} bytes (not executed)`);

  await mount('dsh-session');
  await mount('dsh-session-query');
  stage = 'live session query';
  const session = ctx.get('sessions').create('engine-smoke');
  const query = ctx.get('sessionQuery');
  const records = await query.listSessions();
  assert.equal(records.length, 1);
  assert.equal(records[0].header.id, session.id);
  assert.equal(records[0].live, true);
  assert.equal(records[0].persisted, false);
  const snapshot = await query.readSession(session.id);
  assert.equal(snapshot.session.id, session.id);
  assert.deepEqual(snapshot.events, []);
  console.log('dsh-session-query: listed and read one live session (no persistence or agent)');
} catch (error) {
  console.error(`FAIL: ${stage}: ${error.message}`);
  process.exitCode = 1;
} finally {
  stage = 'Cordis disposal';
  try {
    if (ctx) {
      await ctx.fiber.dispose();
      assert.equal(ctx.registry.size, 0, 'plugin registrations survived disposal');
    }
    assert.equal(fetchAttempts, 0, 'unexpected fetch attempt');
  } catch (error) {
    console.error(`FAIL: ${stage}: ${error.message}`);
    process.exitCode = 1;
  }
  // Allow normal stdout drain and exit; leaked handles still trip the deadline.
  stage = 'process exit';
  deadline.unref();
}

if (!process.exitCode) console.log('PASS: offline Cordis engine smoke; context disposed');
