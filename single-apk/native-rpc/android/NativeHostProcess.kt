package io.github.ccch1mneyyy.dsh_app.runtime

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import io.flutter.plugin.common.MethodChannel
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** Owns one native `dsh --profile geek-native` child and its stdio JSON-RPC lines. */
internal object NativeHostProcess {
    private const val TAG = "DshNative"

    @Volatile private var process: Process? = null
    @Volatile private var writer: Thread? = null
    @Volatile private var reader: Thread? = null
    @Volatile private var errorReader: Thread? = null
    @Volatile private var queue: LinkedBlockingQueue<String>? = null
    @Volatile private var stopped = false
    @Volatile private var events: MethodChannel? = null
    private val main = Handler(Looper.getMainLooper())
    private val logs = ArrayDeque<String>()

    @Synchronized fun attachChannel(methods: MethodChannel) {
        if (events != null) return
        try {
            val field = MethodChannel::class.java.getDeclaredField("messenger")
            field.isAccessible = true
            val messenger = field.get(methods) as io.flutter.plugin.common.BinaryMessenger
            events = MethodChannel(messenger, "dsh/native-rpc/events")
        } catch (error: Exception) {
            Log.w(TAG, "event channel unavailable: ${error.javaClass.simpleName}")
        }
    }

    private fun emit(method: String, argument: Any?) {
        val channel = events ?: return
        main.post {
            try {
                channel.invokeMethod(method, argument)
            } catch (error: Exception) {
                Log.w(TAG, "event $method failed: ${error.javaClass.simpleName}")
            }
        }
    }

    fun send(line: String): Boolean {
        val target = queue ?: return false
        if (stopped) return false
        return target.offer(line)
    }

    fun logs(): List<String> = synchronized(this) { logs.toList() }

    @Synchronized fun stop() {
        stopped = true
        queue?.clear()
        queue?.offer("")
        val current = process
        process = null
        current?.let {
            runCatching { it.outputStream.close() }
            runCatching { it.destroy() }
            Thread {
                if (!it.waitFor(1500, TimeUnit.MILLISECONDS)) {
                    runCatching { it.destroyForcibly() }
                }
            }.apply { isDaemon = true; start() }
        }
        writer?.interrupt()
    }

    @Synchronized fun start(context: Context): Process {
        NativeTerminal.setContext(context)
        stop()
        stopped = false
        val startupBegin = SystemClock.elapsedRealtime()
        ProvisionRuntime.prepare(context) { builder -> builder.start() }
        val startupPrepared = SystemClock.elapsedRealtime()
        if (stopped) throw TermuxEngine.Failure("Termux setup cancelled")
        val files = DirectHost.storage(context)
        val prefix = File(files, "usr")
        val home = File(files, "home")
        val dshHome = File(home, ".local/share/dsh-geek/engine")
        File(dshHome, "web-token.txt").delete()
        val workspace = File(dshHome, "root/workspace")
        workspace.mkdirs()
        fun required(path: String, executable: Boolean = false): File {
            val file = if (path.startsWith("/")) File(path) else File(prefix, path)
            if (!file.isFile || !file.canRead() || (executable && !file.canExecute())) {
                throw TermuxEngine.Failure("Termux native runtime dependency unavailable: $path")
            }
            return file
        }
        val node = required("bin/node", true)
        val setpriv = required("bin/setpriv", true)
        required("lib/dsh-termux/lib/bin.js")
        val builder = ProcessBuilder(
            setpriv.path, "--pdeathsig", "TERM",
            node.path, File(prefix, "lib/dsh-termux/lib/bin.js").path,
            "--profile", "geek-native",
        ).directory(workspace)
        builder.environment().apply {
            clear()
            put("HOME", home.path)
            put("PREFIX", prefix.path)
            put("PATH", "${prefix.path}/bin:/system/bin")
            put("TMPDIR", File(prefix, "tmp").path)
            put("SHELL", File(prefix, "bin/bash").path)
            put("LANG", "en_US.UTF-8")
            put("DSH_HOME", dshHome.path)
            put("DSH_AGENTS_HOME", File(home, ".local/share/dsh-geek/agents").path)
            put("DSH_TELEMETRY_DISABLED", "1")
            put("DSH_GEEK_PROFILE", "geek-native")
            val compileCache = File(context.cacheDir, "node-compile-cache/${ProvisionRuntime.EXPECTED_ENGINE}")
            if (compileCache.mkdirs() || compileCache.isDirectory) put("NODE_COMPILE_CACHE", compileCache.path)
        }
        val child = builder.start()
        val startupSpawned = SystemClock.elapsedRealtime()
        Log.i("DshStartup", "host prepare=${startupPrepared - startupBegin}ms spawn=${startupSpawned - startupPrepared}ms")
        process = child
        val outQueue = LinkedBlockingQueue<String>()
        queue = outQueue
        writer = Thread({
            try {
                OutputStreamWriter(child.outputStream, StandardCharsets.UTF_8).use { output ->
                    while (true) {
                        val line = outQueue.take()
                        if (line.isEmpty() && stopped) break
                        output.write(line)
                        output.write("\n")
                        output.flush()
                    }
                }
            } catch (_: Exception) {
                // Child closed its stdin or the host stopped it.
            }
        }, "native-rpc-write").apply { isDaemon = true; start() }
        reader = Thread({
            try {
                BufferedReader(InputStreamReader(child.inputStream, StandardCharsets.UTF_8)).useLines { lines ->
                    lines.forEach { line ->
                        if (line.isNotEmpty()) emit("line", line)
                    }
                }
            } catch (_: Exception) {
                // stdout is only a protocol stream; closing it ends the client.
            }
        }, "native-rpc-read").apply { isDaemon = true; start() }
        errorReader = Thread({
            try {
                BufferedReader(InputStreamReader(child.errorStream, StandardCharsets.UTF_8)).useLines { lines ->
                    lines.forEach { line ->
                        if (line.isNotEmpty()) {
                            if (line.startsWith("[dsh-startup] ")) {
                                Log.i("DshStartup", line.removePrefix("[dsh-startup] "))
                            } else {
                                Log.w(TAG, line.take(4000))
                                synchronized(this) {
                                    logs.addLast(line.take(4000))
                                    while (logs.size > 400) logs.removeFirst()
                                }
                            }
                        }
                    }
                }
            } catch (_: Exception) {
                // Process ended.
            }
        }, "native-rpc-err").apply { isDaemon = true; start() }
        Thread({
            val code = try { child.waitFor() } catch (_: InterruptedException) { -1 }
            if (process === child) {
                process = null
                queue = null
                emit("exit", code)
            }
        }, "native-rpc-exit").apply { isDaemon = true; start() }
        return child
    }
}
