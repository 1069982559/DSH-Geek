import { Context } from '@deepseek-ai/cordis'
import Schema from '@deepseek-ai/schemastery'
import { JsonRpcLineTransport } from '@deepseek-ai/dsh-sdk-protocol'
import { HarnessSdkJsonRpcServer } from '@deepseek-ai/dsh-sdk-jsonrpc-server'
import { readFileSync, writeFileSync } from 'node:fs'
import { dirname, resolve } from 'node:path'

const name = 'geek-native-rpc'
const inject = ['agents']
const Config = Schema.object({
  maxTokensAsSuccess: Schema.boolean().default(true),
  startupWaitMs: Schema.natural().default(5000),
})

const ENGINE_PACKAGE = resolve(dirname(process.argv[1] ?? '.'), '..', 'package.json')

function engineIdentity() {
  try {
    const manifest = JSON.parse(readFileSync(ENGINE_PACKAGE, 'utf8'))
    return { name: manifest.name ?? null, version: manifest.version ?? null }
  } catch {
    return { name: null, version: null }
  }
}

function geekPing(ctx) {
  return {
    ok: true,
    pid: process.pid,
    cwd: process.cwd(),
    engine: engineIdentity(),
    node: process.version,
    platform: process.platform,
    arch: process.arch,
    profile: process.env.DSH_GEEK_PROFILE ?? null,
    dshHome: process.env.DSH_HOME ?? null,
  }
}

function geekDoctor(ctx) {
  const llm = ctx.get('llm')
  const persistence = ctx.get('sessionPersistence')
  const agents = ctx.get('agents')
  return {
    ...geekPing(ctx),
    services: {
      llm: llm !== undefined,
      sessionPersistence: persistence !== undefined,
      agents: agents !== undefined,
      approval: ctx.get('approval') !== undefined,
      userQuestions: ctx.get('userQuestions') !== undefined,
      commands: ctx.get('commands') !== undefined,
      gateway: ctx.get('typertGateway') !== undefined,
      connection: ctx.get('connection') !== undefined,
    },
  }
}

async function geekSessionsList(ctx) {
  const persistence = ctx.get('sessionPersistence')
  if (persistence === undefined) throw new Error('session persistence is unavailable')
  const snapshots = await persistence.list()
  return {
    sessions: snapshots.map((snapshot) => ({
      id: String(snapshot.header.id),
      createdAt: snapshot.header.createdAt,
      cwd: snapshot.header.cwd ?? null,
      agentPreset: snapshot.header.agentPreset ?? null,
      origin: snapshot.header.origin ?? null,
      parentSessionId: snapshot.header.parentSession === undefined ? null : String(snapshot.header.parentSession),
      isSeeded: snapshot.header.isSeeded,
      eventCount: snapshot.eventCount ?? null,
      sizeBytes: snapshot.sizeBytes ?? null,
      path: snapshot.location?.path ?? null,
    })),
  }
}

function geekAgentsList(ctx) {
  const agents = ctx.get('agents')
  if (agents === undefined) throw new Error('agent registry is unavailable')
  return {
    agents: agents.list().map((agent) => {
      const selection = agent.model?.current?.() ?? null
      return {
        id: String(agent.id),
        sessionId: String(agent.session.id),
        status: agent.status,
        provider: selection?.provider ?? null,
        model: selection?.model ?? null,
        reasoningEffort: selection?.reasoningEffort ?? null,
      }
    }),
  }
}

async function geekModelsList(ctx) {
  const llm = ctx.get('llm')
  if (llm === undefined) throw new Error('LLM service is unavailable')
  const providers = []
  for (const provider of llm.listProviders()) {
    try {
      const models = await llm.listModels(provider.id)
      providers.push({
        id: provider.id,
        name: provider.name,
        models: models.map((model) => ({
          id: model.id,
          name: model.name,
          description: model.description ?? null,
          inputModalities: model.inputModalities ?? null,
        })),
      })
    } catch (error) {
      providers.push({
        id: provider.id,
        name: provider.name,
        models: [],
        error: error instanceof Error ? error.message : String(error),
      })
    }
  }
  return { providers }
}

function encodeJson(value, seen = new Set()) {
  if (value === null || typeof value === 'string' || typeof value === 'boolean') return value
  if (typeof value === 'number') return Number.isFinite(value) ? value : null
  if (typeof value === 'bigint') return value.toString()
  if (value instanceof Uint8Array) return { $bytes: Buffer.from(value).toString('base64') }
  if (typeof value !== 'object') return null
  if (seen.has(value)) return null
  seen.add(value)
  try {
    if (Array.isArray(value)) return value.map((item) => encodeJson(item, seen))
    if (typeof value.toJSON === 'function') return encodeJson(value.toJSON(), seen)
    const out = {}
    for (const key of Object.keys(value)) {
      const item = value[key]
      if (typeof item === 'function') continue
      out[key] = encodeJson(item, seen)
    }
    return out
  } finally {
    seen.delete(value)
  }
}

function remoteError(error) {
  if (error && typeof error === 'object') {
    const code = typeof error.code === 'string' ? error.code : 'gateway/internal'
    const message = typeof error.message === 'string' ? error.message : String(error)
    const details = error.details && typeof error.details === 'object' ? encodeJson(error.details) : {}
    return { code, message, details }
  }
  return { code: 'gateway/internal', message: String(error), details: {} }
}

function createUplinkQueue() {
  const items = []
  let waiter
  let ended = false
  let failure
  const wake = () => {
    const resolve = waiter
    waiter = undefined
    resolve?.()
  }
  return {
    push(value) {
      if (ended) throw new Error('uplink already ended')
      items.push(value)
      wake()
    },
    end() {
      if (ended) return
      ended = true
      wake()
    },
    fail(error) {
      if (ended) return
      ended = true
      failure = error
      wake()
    },
    iterable: {
      [Symbol.asyncIterator]() {
        return {
          async next() {
            while (true) {
              if (items.length > 0) return { value: items.shift(), done: false }
              if (failure !== undefined) throw failure
              if (ended) return { value: undefined, done: true }
              await new Promise((resolve) => { waiter = resolve })
            }
          },
          async return() {
            ended = true
            wake()
            return { value: undefined, done: true }
          },
        }
      },
    },
  }
}

function apply(ctx, config) {
  const rootFiber = ctx[Context.root].fiber
  const transport = new JsonRpcLineTransport(process.stdin, process.stdout)
  const server = new HarnessSdkJsonRpcServer(ctx, transport, {
    maxTokensAsSuccess: config.maxTokensAsSuccess,
    startupWaitMs: config.startupWaitMs,
  })
  ctx.provide('sdkSessionActivation', { ready: true })
  const webTokenFile = process.env.DSH_HOME ? resolve(process.env.DSH_HOME, 'web-token.txt') : null
  if (webTokenFile) {
    ctx.inject(['webServer'], (webCtx) => {
      const publish = () => {
        try {
          const webServer = webCtx.get('webServer') ?? ctx.get('webServer')
          if (!webServer) return
          const baseUrl = typeof webServer.getOrigin === 'function' ? webServer.getOrigin() : 'http://127.0.0.1'
          const entries = []
          ctx.emit(webServer, 'webserver/entry-url', baseUrl, entries)
          for (const entry of entries) {
            try {
              const token = new URL(entry.url).searchParams.get('token')
              if (token) {
                writeFileSync(webTokenFile, token)
                return
              }
            } catch {}
          }
        } catch {}
      }
      const loader = ctx.get('loader')
      const settled = loader && typeof loader.await === 'function' ? loader.await() : undefined
      if (settled && typeof settled.then === 'function') settled.then(publish, () => {})
      else publish()
    })
  }


  // Sessions created through the SessionController (for example by a
  // schedule's `new_once` target) are live in the AgentRegistry but are not
  // in the SDK server's own session map. Resolve those before the SDK
  // activation handler tries to resume the same Session.
  ctx.on('schedule/resolve-agent', (sessionId, next) => {
    const live = ctx.get('agents')?.get(sessionId)
    return live === undefined ? next() : live
  }, { prepend: true })

  let peer
  let closed = false
  const streams = new Map()

  function requireGateway() {
    const gateway = ctx.get('typertGateway')
    if (gateway === undefined) throw new Error('typert gateway is unavailable in this profile')
    return gateway
  }

  function requirePeer() {
    if (peer !== undefined) return peer
    const connection = ctx.get('connection')
    if (connection === undefined) throw new Error('connection service is unavailable in this profile')
    peer = connection.createPeer({ principal: { kind: 'owner' }, interactions: 'answer' })
    return peer
  }

  function notifyFrame(streamId, frame) {
    if (closed) return
    try {
      transport.notify('geek/stream/frame', { streamId, ...frame })
    } catch {
      // stdout is gone; the root teardown will close the process.
    }
  }

  async function openStream(params) {
    const streamId = params?.streamId
    const endpoint = params?.endpoint
    if (typeof streamId !== 'string' || streamId.length === 0 || streamId.length > 256) throw new Error('geek/stream/open requires a streamId')
    if (typeof endpoint !== 'string' || endpoint.length === 0) throw new Error('geek/stream/open requires an endpoint')
    if (streams.has(streamId)) throw new Error(`stream is already open: ${streamId}`)
    const payload = params?.payload && typeof params.payload === 'object' ? params.payload : { args: {} }
    const gateway = requireGateway()
    const control = new AbortController()
    const queue = createUplinkQueue()
    const record = { control, queue, closed: false }
    streams.set(streamId, record)
    let source
    try {
      source = await gateway.openWireStream(endpoint, payload, queue.iterable, requirePeer(), control.signal, control, 262144)
    } catch (error) {
      streams.delete(streamId)
      record.closed = true
      queue.fail(error)
      notifyFrame(streamId, { type: 'error', error: remoteError(error) })
      return { opened: false }
    }
    ;(async () => {
      try {
        for await (const value of source) {
          if (record.closed || closed) break
          notifyFrame(streamId, { type: 'item', value: encodeJson(value) })
        }
        if (!record.closed) notifyFrame(streamId, { type: 'end' })
      } catch (error) {
        if (!record.closed) notifyFrame(streamId, { type: 'error', error: remoteError(error) })
      } finally {
        record.closed = true
        if (streams.get(streamId) === record) streams.delete(streamId)
        queue.end()
      }
    })()
    return { opened: true }
  }

  async function closeStream(streamId, reason) {
    const record = streams.get(streamId)
    if (record === undefined) return false
    record.closed = true
    streams.delete(streamId)
    record.queue.fail(new Error(reason))
    record.control.abort(new Error(reason))
    return true
  }

  const COMPAT_ENDPOINTS = {
    'session/modelCatalog': 'models/catalog',
    'session/initializeDefaultModel': 'models/initializeDefaultModel',
  }

  async function geekRpc(params) {
    const requested = params?.endpoint
    if (typeof requested !== 'string' || requested.length === 0) throw new Error('geek/rpc requires an endpoint')
    const endpoint = COMPAT_ENDPOINTS[requested] ?? requested
    const args = params?.args && typeof params.args === 'object' && !Array.isArray(params.args) ? params.args : {}
    const gateway = requireGateway()
    const result = await gateway.dispatchRpc(endpoint, { args }, new AbortController().signal, requirePeer())
    if (result && result.ok === true) {
      const out = { ok: true, value: encodeJson(result.value) }
      if (Array.isArray(result.attachments) && result.attachments.length > 0) {
        out.attachments = result.attachments.map((attachment) => ({
          path: attachment.path,
          data: Buffer.from(attachment.bytes).toString('base64'),
        }))
      }
      return out
    }
    return { ok: false, error: encodeJson(result?.error ?? { code: 'gateway/internal', message: 'empty gateway failure', details: {} }) }
  }

  async function geekRequest(method, params) {
    switch (method) {
      case 'geek/ping':
        return geekPing(ctx)
      case 'geek/doctor/status':
        return geekDoctor(ctx)
      case 'geek/sessions/list':
        return geekSessionsList(ctx)
      case 'geek/agents/list':
        return geekAgentsList(ctx)
      case 'geek/models/list':
        return geekModelsList(ctx)
      case 'geek/rpc':
        return geekRpc(params)
      case 'geek/stream/open':
        return openStream(params)
      case 'geek/stream/send': {
        const record = streams.get(params?.streamId)
        if (record === undefined) throw new Error('unknown geek stream')
        record.queue.push(params.value)
        return {}
      }
      case 'geek/stream/end': {
        const record = streams.get(params?.streamId)
        if (record !== undefined) record.queue.end()
        return {}
      }
      case 'geek/stream/cancel':
        return { cancelled: await closeStream(params?.streamId, 'cancelled by client') }
      default:
        throw new Error(`unknown geek method: ${method}`)
    }
  }

  let exitTask
  const disposeAndExit = () => {
    exitTask ??= (async () => {
      closed = true
      await Promise.allSettled([...streams.keys()].map((id) => closeStream(id, 'server shutting down')))
      await Promise.allSettled([Promise.resolve().then(() => transport.flush())])
      await Promise.allSettled([Promise.resolve().then(() => rootFiber.dispose())])
      process.exit(0)
    })()
    return exitTask
  }
  transport.onRequest(async (method, params) => {
    if (method.startsWith('geek/')) return geekRequest(method, params)
    if (method === 'initialize') await ctx.get('loader')?.await()
    const result = await server.handleRequest(method, params)
    if (method === 'shutdown') setImmediate(disposeAndExit)
    return result
  })
  ctx.effect(() => {
    transport.start()
    return async () => {
      closed = true
      for (const id of [...streams.keys()]) await closeStream(id, 'server disposing')
      try { await peer?.dispose() } catch {}
      await server.shutdown()
      transport.close()
    }
  }, 'geek-native-rpc.serve')
}

export { Config, apply, inject, name }
