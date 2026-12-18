import { Context } from '@deepseek-ai/cordis'
import Schema from '@deepseek-ai/schemastery'
import { JsonRpcLineTransport } from '@deepseek-ai/dsh-sdk-protocol'
import { HarnessSdkJsonRpcServer } from '@deepseek-ai/dsh-sdk-jsonrpc-server'
import { createHash, randomUUID } from 'node:crypto'
import { chmodSync, mkdirSync, readFileSync, readdirSync, unlinkSync, writeFileSync } from 'node:fs'
import { flushCompileCache } from 'node:module'
import { dirname, join, resolve, sep } from 'node:path'

const name = 'geek-native-rpc'
const inject = ['agents']
const Config = Schema.object({
  maxTokensAsSuccess: Schema.boolean().default(true),
  startupWaitMs: Schema.natural().default(5000),
  streamBatchMs: Schema.natural().default(12),
  attachmentRefs: Schema.boolean().default(true),
})

const STREAM_BATCH_MAX_ITEMS = 128
const STREAM_BATCH_MAX_BYTES = 256 * 1024
const ATTACHMENT_REF_MAX_BYTES = 64 * 1024 * 1024
const ATTACHMENT_REF_TTL_MS = 30_000

const ENGINE_PACKAGE = resolve(dirname(process.argv[1] ?? '.'), '..', 'package.json')
const moduleLoadedAt = performance.now()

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

const SPEECH_TTS_PATH = '/v1/tools/tts'
const SPEECH_ASR_PATH = '/v1/tools/asr'
const SPEECH_TTS_TEXT_LIMIT = 5000
const SPEECH_TTS_AUDIO_LIMIT = 64 * 1024 * 1024
const SPEECH_ASR_RECORDING_LIMIT = 8 * 1024 * 1024
const SPEECH_ERROR_LIMIT = 16 * 1024
const SPEECH_RESULT_LIMIT = 64 * 1024

function speechFailure(code, message) {
  return { ok: false, error: { code, message: String(message ?? 'Speech request failed').slice(0, 300) } }
}

function speechDetail(buffer) {
  if (buffer === undefined || buffer.length === 0) return ''
  const text = buffer.toString('utf8').trim()
  try {
    const json = JSON.parse(text)
    const message = json && typeof json === 'object' && json.error && typeof json.error.message === 'string'
      ? json.error.message
      : typeof json?.message === 'string' ? json.message : ''
    return message.replace(/\s+/g, ' ').slice(0, 300)
  } catch {
    return text.replace(/\s+/g, ' ').slice(0, 300)
  }
}

async function readLimitedBody(body, limit) {
  if (body === null || body === undefined) return Buffer.alloc(0)
  const chunks = []
  let total = 0
  for await (const chunk of body) {
    const buffer = Buffer.from(chunk)
    const room = limit - total
    if (room <= 0) break
    chunks.push(buffer.length <= room ? buffer : buffer.subarray(0, room))
    total += Math.min(buffer.length, room)
    if (total >= limit) {
      try { await body.cancel() } catch {}
      break
    }
  }
  return Buffer.concat(chunks, total)
}

/** The engine's DeepSeek request authentication decides who pays: account first, then API key. */
async function authorizeSpeech(ctx, path, signal) {
  const auth = ctx.get('deepseekAuth')
  if (auth === undefined) return { error: 'speech/service-unavailable', message: 'DeepSeek authentication is unavailable' }
  for (const kind of ['account', 'api-key']) {
    let authorization
    try {
      authorization = await auth.authorize({
        consumer: 'geek-native-rpc',
        accepts: ['account', 'api-key'],
        billing: kind,
        destination: { path },
      }, signal)
    } catch (error) {
      if (signal?.aborted) throw error
      const code = error && typeof error === 'object' ? error.code : undefined
      if (code === 'INVALID_CREDENTIAL') {
        return {
          error: kind === 'api-key' ? 'speech/unauthorized' : 'speech/sign-in-required',
          message: error.message,
        }
      }
      if (code === 'UNRESOLVED_CONNECTION') {
        return { error: 'speech/service-unavailable', message: error.message }
      }
      throw error
    }
    if (authorization !== undefined) return { authorization }
  }
  return undefined
}

async function speechStatus(ctx) {
  const auth = ctx.get('deepseekAuth')
  let route = null
  if (auth !== undefined) {
    for (const kind of ['account', 'api-key']) {
      try {
        const [candidate] = auth.candidates({
          consumer: 'geek-native-rpc',
          accepts: ['account', 'api-key'],
          billing: kind,
          destination: { path: SPEECH_TTS_PATH },
        })
        if (candidate === undefined || 'unresolved' in candidate) continue
        if (await candidate.configured()) {
          route = kind
          break
        }
      } catch {}
    }
  }
  return { route, ready: route !== null, tts: route !== null, asr: route !== null }
}

async function speechHttpFailure(response, kind) {
  const body = await readLimitedBody(response.body, SPEECH_ERROR_LIMIT).catch(() => Buffer.alloc(0))
  if (response.status === 401 && kind === 'account') {
    try { await response.reject?.() } catch {}
  }
  let code
  if (response.status === 401) code = kind === 'account' ? 'speech/sign-in-required' : 'speech/unauthorized'
  else if (response.status === 402) code = 'speech/insufficient-balance'
  else if (response.status === 413) code = 'speech/too-large'
  else if (response.status === 429 || response.status === 503) code = 'speech/rate-limited'
  else if (response.status === 400 || response.status === 404 || response.status === 415) code = 'speech/rejected'
  else if (response.status === 408 || response.status === 504 || (response.status >= 500 && response.status <= 599)) code = 'speech/busy'
  else code = 'speech/upstream-unreachable'
  return speechFailure(code, speechDetail(body) || `DeepSeek returned HTTP ${response.status}`)
}

function speechTransportFailure(error, signal) {
  if (error?.name === 'TimeoutError' || error?.name === 'AbortError') return speechFailure('speech/busy', 'Speech request timed out')
  const message = error instanceof Error ? error.message : 'Unable to reach the DeepSeek speech service'
  return speechFailure('speech/upstream-unreachable', message)
}

async function speechRequest(ctx, path, call, timeoutMs) {
  const signal = AbortSignal.timeout(timeoutMs)
  let authorized
  try {
    authorized = await authorizeSpeech(ctx, path, signal)
  } catch (error) {
    if (signal.aborted) return speechTransportFailure(error, signal)
    return speechFailure('speech/service-unavailable', error instanceof Error ? error.message : String(error))
  }
  if (authorized === undefined) return speechFailure('speech/no-credential', 'Sign in to DeepSeek or configure a DeepSeek API key')
  if (authorized.error !== undefined) return speechFailure(authorized.error, authorized.message)
  const authorization = authorized.authorization
  let response
  try {
    response = await call(authorization, signal)
  } catch (error) {
    if (signal.aborted) return speechTransportFailure(error, signal)
    return speechFailure('speech/upstream-unreachable', error instanceof Error ? error.message : 'Unable to reach the DeepSeek speech service')
  }
  if (response.status !== 200) {
    const error = await speechHttpFailure(response, authorization.kind)
    if (response.status === 401 && authorization.kind === 'account') {
      try { await authorization.reject?.() } catch {}
    }
    return error
  }
  return { authorization, response, signal }
}

async function speechTts(ctx, params) {
  const text = typeof params?.text === 'string' ? params.text : ''
  if (text.trim().length === 0) return speechFailure('speech/rejected', 'Speech text is empty')
  if (text.length > SPEECH_TTS_TEXT_LIMIT) return speechFailure('speech/rejected', 'Speech text is too long')
  const voice = params?.voice === 'tide' ? 'tide' : 'stella'
  const result = await speechRequest(ctx, SPEECH_TTS_PATH, (authorization, signal) => fetch(authorization.endpoint, {
    method: 'POST',
    redirect: 'error',
    signal,
    headers: { ...authorization.headers, 'content-type': 'application/json' },
    body: JSON.stringify({ text, voice_id: voice, format: 'pcm', filter_markdown: true }),
  }), 120_000)
  if (result.ok === false) return result
  const { response, signal } = result
  const contentType = (response.headers.get('content-type') ?? '').toLowerCase()
  if (contentType.includes('json')) {
    const body = await readLimitedBody(response.body, SPEECH_ERROR_LIMIT).catch(() => Buffer.alloc(0))
    return speechFailure('speech/rejected', speechDetail(body) || 'DeepSeek returned text instead of audio')
  }
  const chunks = []
  let total = 0
  try {
    for await (const chunk of response.body) {
      const buffer = Buffer.from(chunk)
      total += buffer.length
      if (total > SPEECH_TTS_AUDIO_LIMIT) {
        try { await response.body.cancel() } catch {}
        return speechFailure('speech/too-large', 'Speech audio exceeds the size limit')
      }
      chunks.push(buffer)
    }
  } catch (error) {
    if (signal.aborted) return speechTransportFailure(error, signal)
    return speechFailure('speech/upstream-unreachable', error instanceof Error ? error.message : 'Speech audio ended early')
  }
  if (total === 0) return speechFailure('speech/busy', 'DeepSeek returned no audio')
  return { ok: true, pcm: Buffer.concat(chunks, total).toString('base64'), sampleRate: 24000 }
}

async function speechAsr(ctx, params) {
  const encoded = typeof params?.audio === 'string' ? params.audio : ''
  if (encoded.length === 0) return speechFailure('speech/rejected', 'Speech recording is empty')
  if (encoded.length > Math.ceil(SPEECH_ASR_RECORDING_LIMIT / 3) * 4 + 16) return speechFailure('speech/too-large', 'Speech recording exceeds the size limit')
  let recording
  try {
    recording = Buffer.from(encoded, 'base64')
  } catch {
    return speechFailure('speech/rejected', 'Speech recording is invalid base64')
  }
  if (recording.length === 0) return speechFailure('speech/rejected', 'Speech recording is empty')
  if (recording.toString('base64') !== encoded) return speechFailure('speech/rejected', 'Speech recording is not canonical base64')
  if (recording.length > SPEECH_ASR_RECORDING_LIMIT) return speechFailure('speech/too-large', 'Speech recording exceeds the size limit')
  const result = await speechRequest(ctx, SPEECH_ASR_PATH, (authorization, signal) => {
    const boundary = `dsh-geek-${randomUUID()}`
    const body = Buffer.concat([
      Buffer.from(`--${boundary}\r\nContent-Disposition: form-data; name="file"; filename="recording.wav"\r\nContent-Type: audio/wav\r\n\r\n`),
      recording,
      Buffer.from(`\r\n--${boundary}--\r\n`),
    ])
    return fetch(authorization.endpoint, {
      method: 'POST',
      redirect: 'error',
      signal,
      headers: { ...authorization.headers, 'content-type': `multipart/form-data; boundary=${boundary}` },
      body,
    })
  }, 90_000)
  if (result.ok === false) return result
  const { response } = result
  let body
  try {
    body = await readLimitedBody(response.body, SPEECH_RESULT_LIMIT)
  } catch (error) {
    return speechFailure('speech/upstream-unreachable', error instanceof Error ? error.message : 'Speech result could not be read')
  }
  let parsed
  try {
    parsed = JSON.parse(body.toString('utf8'))
  } catch {
    return speechFailure('speech/upstream-unreachable', 'DeepSeek returned an invalid speech response')
  }
  if (!parsed || typeof parsed !== 'object' || typeof parsed.text !== 'string') {
    return speechFailure('speech/upstream-unreachable', 'DeepSeek returned no recognized text')
  }
  return { ok: true, text: parsed.text.trim() }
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
  const appliedAt = performance.now()
  let webInjectedAt = 0
  const rootFiber = ctx[Context.root].fiber
  const transport = new JsonRpcLineTransport(process.stdin, process.stdout)
  const server = new HarnessSdkJsonRpcServer(ctx, transport, {
    maxTokensAsSuccess: config.maxTokensAsSuccess,
    startupWaitMs: config.startupWaitMs,
  })
  ctx.provide('sdkSessionActivation', { ready: true })
  let compileCacheFlushed = false
  const flushStartupCompileCache = () => {
    if (compileCacheFlushed || !process.env.NODE_COMPILE_CACHE) return
    compileCacheFlushed = true
    try { flushCompileCache() } catch {}
  }
  const webTokenFile = process.env.DSH_HOME ? resolve(process.env.DSH_HOME, 'web-token.txt') : null
  if (webTokenFile) {
    ctx.inject(['webServer'], (webCtx) => {
      webInjectedAt = performance.now()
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
      const ready = () => {
        const readyAt = performance.now()
        publish()
        const tokenAt = performance.now()
        const flushStart = performance.now()
        flushStartupCompileCache()
        const flushEnd = performance.now()
        try {
          process.stderr.write(`[dsh-startup] engine module=${moduleLoadedAt.toFixed(1)} apply=${appliedAt.toFixed(1)} web=${webInjectedAt.toFixed(1)} ready=${readyAt.toFixed(1)} token=${tokenAt.toFixed(1)} flush=${(flushEnd - flushStart).toFixed(1)} apply_from_module=${(appliedAt - moduleLoadedAt).toFixed(1)} loader_wait=${(readyAt - webInjectedAt).toFixed(1)}\n`)
        } catch {}
      }
      if (settled && typeof settled.then === 'function') settled.then(ready, ready)
      else ready()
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
  const metrics = {
    rpcRequests: 0,
    rpcBytes: 0,
    notifyWrites: 0,
    notifyBytes: 0,
    streamOpened: 0,
    streamFrames: 0,
    streamFramesSent: 0,
    streamBatchesSent: 0,
    streamBytes: 0,
    streamPendingBytes: 0,
    streamQueuePeakBytes: 0,
    streamBackpressureCount: 0,
    streamDrainCount: 0,
    streamDroppedFrames: 0,
    streamCancelledPendingFrames: 0,
    streamFirstItemLatencyMs: null,
    attachmentRefs: 0,
    attachmentRefFallbacks: 0,
    attachmentInlineCount: 0,
    attachmentInlineBytes: 0,
    attachmentReleased: 0,
    attachmentExpired: 0,
  }
  const batchMs = process.env.DSH_GEEK_RPC_BATCH_MS === undefined
    ? Math.max(0, Math.min(100, Number(config.streamBatchMs) || 0))
    : Math.max(0, Math.min(100, Number(process.env.DSH_GEEK_RPC_BATCH_MS) || 0))
  let pendingFrames = []
  let pendingBytes = 0
  let pendingTimer = null
  let drainPromise = null

  function waitDrain() {
    if (drainPromise) return drainPromise
    drainPromise = new Promise((resolveDrain) => {
      process.stdout.once('drain', () => {
        drainPromise = null
        metrics.streamDrainCount++
        resolveDrain()
      })
    })
    return drainPromise
  }

  function writeNotificationLine(method, params) {
    if (closed) return undefined
    const text = `${JSON.stringify({ jsonrpc: '2.0', method, params })}\n`
    const bytes = Buffer.byteLength(text)
    metrics.notifyWrites++
    metrics.notifyBytes += bytes
    let ok = true
    try {
      ok = process.stdout.write(text)
    } catch {
      return undefined
    }
    if (ok === false) {
      metrics.streamBackpressureCount++
      return waitDrain()
    }
    return undefined
  }

  function flushPendingFrames() {
    if (pendingTimer) {
      clearTimeout(pendingTimer)
      pendingTimer = null
    }
    if (pendingFrames.length === 0) return Promise.resolve()
    const frames = pendingFrames
    const bytes = pendingBytes
    pendingFrames = []
    pendingBytes = 0
    metrics.streamPendingBytes = 0
    metrics.streamBatchesSent++
    metrics.streamFramesSent += frames.length
    metrics.streamBytes += bytes
    return writeNotificationLine('geek/stream/frames', { frames }) ?? Promise.resolve()
  }

  function discardPendingFrames(streamId) {
    if (pendingFrames.length === 0) return
    if (streamId === undefined) {
      metrics.streamCancelledPendingFrames += pendingFrames.length
      pendingFrames = []
      pendingBytes = 0
      metrics.streamPendingBytes = 0
      if (pendingTimer) {
        clearTimeout(pendingTimer)
        pendingTimer = null
      }
      return
    }
    const kept = []
    let bytes = 0
    for (const frame of pendingFrames) {
      if (frame.streamId === streamId) metrics.streamCancelledPendingFrames++
      else {
        kept.push(frame)
        bytes += Buffer.byteLength(JSON.stringify(frame))
      }
    }
    if (kept.length !== pendingFrames.length) {
      pendingFrames = kept
      pendingBytes = bytes
      metrics.streamPendingBytes = bytes
      if (kept.length === 0 && pendingTimer) {
        clearTimeout(pendingTimer)
        pendingTimer = null
      }
    }
  }

  function isImmediateItem(value) {
    if (value === null || typeof value !== 'object' || Array.isArray(value)) return false
    if (value.type === 'ready' || value.type === 'cancel' || value.type === 'waterfall') return true
    if (value.type === 'emit' && typeof value.event === 'string') {
      return value.event.startsWith('approval/') || value.event.startsWith('user-questions/')
    }
    return false
  }

  function schedulePendingFlush() {
    if (pendingTimer || batchMs <= 0) return
    pendingTimer = setTimeout(() => {
      pendingTimer = null
      void flushPendingFrames()
    }, batchMs)
    pendingTimer.unref?.()
  }

  function notifyFrame(record, frame) {
    if (closed || record.closed) return Promise.resolve()
    const streamId = record.id
    metrics.streamFrames++
    if (frame.type === 'item' && record.firstItemSent && !isImmediateItem(frame.value) && batchMs > 0) {
      const entry = { streamId, ...frame }
      const bytes = Buffer.byteLength(JSON.stringify(entry))
      let flushPromise
      if (pendingFrames.length > 0 && pendingBytes + bytes > STREAM_BATCH_MAX_BYTES) {
        flushPromise = flushPendingFrames()
      }
      pendingFrames.push(entry)
      pendingBytes += bytes
      metrics.streamPendingBytes = pendingBytes
      if (pendingBytes > metrics.streamQueuePeakBytes) metrics.streamQueuePeakBytes = pendingBytes
      if (pendingFrames.length >= STREAM_BATCH_MAX_ITEMS || pendingBytes >= STREAM_BATCH_MAX_BYTES) {
        const currentFlush = flushPendingFrames()
        return flushPromise === undefined ? currentFlush : flushPromise.then(() => currentFlush)
      }
      schedulePendingFlush()
      return flushPromise ?? Promise.resolve()
    }
    return flushPendingFrames().then(() => {
      if (closed || record.closed) return undefined
      if (frame.type === 'item' && record.firstItemLatencyMs === null) {
        record.firstItemLatencyMs = performance.now() - record.openedAt
        metrics.streamFirstItemLatencyMs = record.firstItemLatencyMs
      }
      if (frame.type === 'item') record.firstItemSent = true
      const payload = { streamId, ...frame }
      metrics.streamFramesSent++
      metrics.streamBytes += Buffer.byteLength(JSON.stringify(payload))
      return writeNotificationLine('geek/stream/frame', payload)
    })
  }

  let refsDir = null
  const attachmentRefs = new Map()
  if (config.attachmentRefs !== false && process.env.DSH_HOME) {
    try {
      refsDir = resolve(process.env.DSH_HOME, 'attachment-refs')
      mkdirSync(refsDir, { recursive: true, mode: 0o700 })
      chmodSync(refsDir, 0o700)
      for (const name of readdirSync(refsDir)) {
        try {
          const stale = resolve(refsDir, name)
          if (stale.startsWith(refsDir + sep)) unlinkSync(stale)
        } catch {}
      }
    } catch {
      refsDir = null
    }
  }

  function releaseAttachmentRef(id) {
    if (typeof id !== 'string') return false
    const entry = attachmentRefs.get(id)
    if (entry === undefined) return false
    attachmentRefs.delete(id)
    clearTimeout(entry.timer)
    try { unlinkSync(entry.path) } catch {}
    metrics.attachmentReleased++
    return true
  }

  function releaseAllAttachmentRefs() {
    for (const id of [...attachmentRefs.keys()]) releaseAttachmentRef(id)
  }

  function createAttachmentRef(attachment) {
    if (!refsDir || attachment === null || attachment === undefined) return null
    try {
      const bytes = Buffer.from(attachment.bytes)
      if (bytes.length > ATTACHMENT_REF_MAX_BYTES) {
        metrics.attachmentRefFallbacks++
        return null
      }
      const id = randomUUID()
      const path = resolve(refsDir, `${id}.bin`)
      if (!path.startsWith(refsDir + sep)) {
        metrics.attachmentRefFallbacks++
        return null
      }
      writeFileSync(path, bytes, { flag: 'wx', mode: 0o600 })
      const sha256 = createHash('sha256').update(bytes).digest('hex')
      const expiresAt = Date.now() + ATTACHMENT_REF_TTL_MS
      const timer = setTimeout(() => {
        if (attachmentRefs.has(id)) metrics.attachmentExpired++
        releaseAttachmentRef(id)
      }, ATTACHMENT_REF_TTL_MS)
      timer.unref?.()
      attachmentRefs.set(id, { path, timer, size: bytes.length, sha256, expiresAt })
      metrics.attachmentRefs++
      return { id, path, size: bytes.length, sha256, expiresAt }
    } catch {
      metrics.attachmentRefFallbacks++
      return null
    }
  }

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
    const record = {
      id: streamId,
      control,
      queue,
      closed: false,
      openedAt: performance.now(),
      firstItemSent: false,
      firstItemLatencyMs: null,
    }
    streams.set(streamId, record)
    metrics.streamOpened++
    let source
    try {
      source = await gateway.openWireStream(endpoint, payload, queue.iterable, requirePeer(), control.signal, control, 262144)
    } catch (error) {
      streams.delete(streamId)
      record.closed = true
      queue.fail(error)
      await notifyFrame(record, { type: 'error', error: remoteError(error) })
      return { opened: false }
    }
    ;(async () => {
      try {
        for await (const value of source) {
          if (record.closed || closed) break
          await notifyFrame(record, { type: 'item', value: encodeJson(value) })
        }
        if (!record.closed) await notifyFrame(record, { type: 'end' })
      } catch (error) {
        if (!record.closed) await notifyFrame(record, { type: 'error', error: remoteError(error) })
      } finally {
        if (!record.closed) discardPendingFrames(streamId)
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
    discardPendingFrames(streamId)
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
        const wantsRefs = params?.capabilities?.attachmentRefs === true
        out.attachments = result.attachments.map((attachment) => {
          if (wantsRefs) {
            const ref = createAttachmentRef(attachment)
            if (ref !== null) return { path: attachment.path, ref }
          }
          const bytes = Buffer.from(attachment.bytes)
          metrics.attachmentInlineCount++
          metrics.attachmentInlineBytes += bytes.length
          return { path: attachment.path, data: bytes.toString('base64') }
        })
      }
      return out
    }
    return { ok: false, error: encodeJson(result?.error ?? { code: 'gateway/internal', message: 'empty gateway failure', details: {} }) }
  }

  function geekMetrics(ctx) {
    const memory = process.memoryUsage()
    return {
      ...metrics,
      batchMs,
      attachmentRefsPending: attachmentRefs.size,
      attachmentRefsRoot: refsDir,
      memory: { rss: memory.rss, heapUsed: memory.heapUsed, external: memory.external },
      streamsOpen: streams.size,
      pendingFrames: pendingFrames.length,
    }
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
      case 'geek/speech/status':
        return await speechStatus(ctx)
      case 'geek/speech/tts':
        return await speechTts(ctx, params)
      case 'geek/speech/asr':
        return await speechAsr(ctx, params)
      case 'geek/rpc':
        return geekRpc(params)
      case 'geek/metrics':
        return geekMetrics(ctx)
      case 'geek/attachment/release':
        return { released: releaseAttachmentRef(params?.id) }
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
      discardPendingFrames()
      await Promise.allSettled([...streams.keys()].map((id) => closeStream(id, 'server shutting down')))
      await Promise.allSettled([flushPendingFrames()])
      releaseAllAttachmentRefs()
      await Promise.allSettled([Promise.resolve().then(() => transport.flush())])
      await Promise.allSettled([Promise.resolve().then(() => rootFiber.dispose())])
      process.exit(0)
    })()
    return exitTask
  }
  let firstRequestAt = 0
  let firstResponseLogged = false
  const logFirstResponse = (method, ok) => {
    if (firstResponseLogged) return
    firstResponseLogged = true
    const at = performance.now()
    const safeMethod = String(method).replace(/[^A-Za-z0-9_./-]/g, '?').slice(0, 64)
    try {
      process.stderr.write(`[dsh-startup] engine first_rpc=${at.toFixed(1)} wait=${(at - firstRequestAt).toFixed(1)} ok=${ok} method=${safeMethod}\n`)
    } catch {}
  }
  transport.onRequest(async (method, params) => {
    const first = firstRequestAt === 0
    if (first) firstRequestAt = performance.now()
    try {
      let result
      metrics.rpcRequests++
      if (method.startsWith('geek/')) {
        result = await geekRequest(method, params)
      } else {
        if (method === 'initialize') await ctx.get('loader')?.await()
        result = await server.handleRequest(method, params)
        if (method === 'shutdown') setImmediate(disposeAndExit)
      }
      metrics.rpcBytes += Buffer.byteLength(JSON.stringify(result ?? null))
      if (first) logFirstResponse(method, true)
      return result
    } catch (error) {
      if (first) logFirstResponse(method, false)
      throw error
    }
  })
  transport.onNotification((method, params) => {
    if (typeof method !== 'string' || !method.startsWith('geek/')) return
    void Promise.resolve()
      .then(() => geekRequest(method, params))
      .catch(() => {})
  })
  ctx.effect(() => {
    transport.start()
    return async () => {
      closed = true
      for (const id of [...streams.keys()]) await closeStream(id, 'server disposing')
      discardPendingFrames()
      releaseAllAttachmentRefs()
      try { await peer?.dispose() } catch {}
      await server.shutdown()
      transport.close()
    }
  }, 'geek-native-rpc.serve')
}

export { Config, apply, inject, name }
