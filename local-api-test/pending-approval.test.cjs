// Node 24, installed engine packages only. No engine boot, sockets, user profile or model.
const assert = require('node:assert/strict');
const { createRequire } = require('node:module');
const { dirname, join } = require('node:path');
const { setImmediate: drain } = require('node:timers/promises');
const test = require('node:test');

test('normal Geek write escalation needs an answer, not elapsed time', async t => {
  const load = createRequire(join(process.env.PREFIX, 'lib/dsh-termux/package.json'));
  const { PROFILE_TEMPLATES } = load('@deepseek-ai/dsh-official-bundles');
  const { bundlePatchPaths, composeEntries, loadOverlayPatches } = load('@deepseek-ai/dsh-app-boot');
  const { Context, Service } = load('@deepseek-ai/cordis');
  const { ApprovalService } = load('@deepseek-ai/dsh-user-approval');
  const { TypertGatewayService } = load('@deepseek-ai/dsh-api-gateway');
  const { approveEscalation } = load('@deepseek-ai/dsh-sandbox');
  const files = PROFILE_TEMPLATES.web.bundles.flatMap(name => {
    const manifest = name + '/package.json';
    return bundlePatchPaths(dirname(load.resolve(manifest)), load(manifest).dsh.bundle);
  });
  files.push(join(__dirname, '../full-runtime/workbench.yml'));
  const rows = composeEntries(files.map(file => loadOverlayPatches('test', file)), assert.fail);
  assert.ok(!rows.some(r => r.name === '@deepseek-ai/dsh-experimental-auto-review' && !r.disabled));
  const config = rows.find(r => r.id === 'approval' && !r.disabled).config;
  assert.deepEqual(ApprovalService.Config(config), { policy: 'ask' });
  assert.deepEqual(rows.find(r => r.id === 'permission').config.presets, {
    'read-only': { sandbox: 'read-only', approval: 'ask' },
    'workspace-write': { sandbox: 'workspace-write', approval: 'ask' },
  });

  // Only the open session/projection and owner transport are fixtures. Run the
  // real escalation, approval audit, remote waterfall and pending gateway queue.
  const ctx = new Context();
  t.after(() => ctx.fiber.dispose());
  const audit = [];
  const agent = { ctx, id: 'fixture', session: { append: (type, data) => audit.push({ type, ...data }) } };
  ctx.reflect.provide('sessionProjections', { register: () => ({ stateOf: () => ({ policy: null, turnOpen: true }) }) });
  const approver = new ApprovalService(ctx, config);
  await approver[Service.init]();
  const gateway = new TypertGatewayService(ctx, TypertGatewayService.Config({}));
  load('@deepseek-ai/dsh-api-remotes').apply(ctx);
  const peer = { principal: { kind: 'owner' }, interactions: 'answer', signal: new AbortController().signal };
  const stream = gateway.openRemoteEvents({ args: {} }, peer.signal, peer);
  const { clientId } = (await stream.next()).value;
  const answer = async (eventId, value) => {
    const result = await gateway.dispatchRpc('$events/result', {
      args: { clientId, eventId, outcome: { kind: 'result', value } },
    }, peer.signal, peer);
    assert.equal(result.ok, true);
  };
  t.mock.timers.enable({ apis: ['setTimeout', 'setInterval', 'Date'] });
  for (const decision of ['cancelled', 'rejected', 'allowed-once']) {
    audit.length = 0;
    const caller = new AbortController();
    const result = approveEscalation({ effectiveMode: 'read-only', requestedMode: 'workspace-write',
      subject: 'operation', justification: 'Offline fixture' }, { approver, agent, toolName: 'write',
      callId: decision, signal: caller.signal });
    const frame = (await stream.next()).value;
    assert.equal(frame.event, 'approval/request');
    assert.equal(frame.request.callId, decision);
    t.mock.timers.tick(60_001);
    await drain();
    assert.equal(gateway.getPendingRemoteEvents().length, 1);
    assert.deepEqual(audit.map(e => e.type), ['approval/asked']);
    if (decision === 'cancelled') {
      const timeout = new DOMException('fixture deadline', 'TimeoutError');
      caller.abort(timeout);
      await assert.rejects(result, e => e === timeout);
      assert.equal((await stream.next()).value.type, 'cancel');
      await answer(frame.eventId, 'allowed-once'); // stale reply cannot revive it
    } else {
      await answer(frame.eventId, decision);
      if (decision === 'rejected') await assert.rejects(result, { code: 'SANDBOX_ESCALATION_REJECTED' });
      else assert.equal(await result, 'workspace-write');
    }
    assert.deepEqual(audit.slice(1), [{ type: 'approval/decided', id: audit[0].id, outcome: decision }]);
    assert.equal(gateway.getPendingRemoteEvents().length, 0);
  }
  await stream.return();
});
