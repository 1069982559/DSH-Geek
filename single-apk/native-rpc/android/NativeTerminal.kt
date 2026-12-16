package io.github.ccch1mneyyy.dsh_app.runtime

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.system.Os
import android.system.OsConstants
import android.util.Base64
import android.util.Log
import com.termux.app.TermuxInstaller
import com.termux.terminal.PtyJni
import io.flutter.plugin.common.BinaryMessenger
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileDescriptor
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

/** Ephemeral native Termux PTYs owned by the app process, independent of the engine. */
internal object NativeTerminal {
    private const val TAG = "DshNativeTerm"
    private const val FILES = "/data/data/com.termux/files"
    private const val BUFFER_LIMIT = 128 * 1024

    private val main = Handler(Looper.getMainLooper())
    @Volatile private var appContext: Context? = null
    @Volatile private var events: MethodChannel? = null
    private val sessions = ConcurrentHashMap<String, Session>()

    private class OutputBuffer {
        private val out = ByteArrayOutputStream()

        @Synchronized fun append(data: ByteArray, offset: Int, count: Int) {
            if (count >= BUFFER_LIMIT) {
                out.reset()
                out.write(data, offset + count - BUFFER_LIMIT, BUFFER_LIMIT)
                return
            }
            out.write(data, offset, count)
            if (out.size() > BUFFER_LIMIT) {
                val all = out.toByteArray()
                out.reset()
                out.write(all, all.size - BUFFER_LIMIT, BUFFER_LIMIT)
            }
        }

        @Synchronized fun snapshot(): ByteArray = out.toByteArray()
    }

    private class Session(
        val id: String,
        val shellPath: String,
        val cwd: String,
        val fd: Int,
        val pid: Int,
        @Volatile var cols: Int,
        @Volatile var rows: Int,
    ) {
        val buffer = OutputBuffer()
        val writeLock = Any()
        @Volatile var seq = 0
        @Volatile var running = true
        @Volatile var exitCode: Int? = null
        @Volatile var finished = false
        @Volatile var input: FileInputStream? = null
        @Volatile var output: FileOutputStream? = null
    }

    fun setContext(context: Context?) {
        if (context != null) appContext = context.applicationContext
    }

    @Synchronized fun attachChannel(methods: MethodChannel?) {
        if (events != null || methods == null) return
        try {
            val field = MethodChannel::class.java.getDeclaredField("messenger")
            field.isAccessible = true
            val messenger = field.get(methods) as BinaryMessenger
            events = MethodChannel(messenger, "dsh/native-terminal/events")
        } catch (error: Exception) {
            Log.w(TAG, "terminal event channel unavailable: ${error.javaClass.simpleName}")
        }
    }

    private fun emit(event: String, arguments: Any?) {
        val channel = events ?: return
        main.post {
            try {
                channel.invokeMethod(event, arguments)
            } catch (_: Exception) {
                // Flutter detached.
            }
        }
    }

    private fun resultSuccess(result: MethodChannel.Result, value: Any?) {
        main.post { result.success(value) }
    }

    private fun resultError(result: MethodChannel.Result, code: String, error: Throwable) {
        val message = error.message ?: error.javaClass.simpleName
        main.post { result.error(code, message, null) }
    }

    private fun fdDescriptor(fd: Int): FileDescriptor {
        val field = FileDescriptor::class.java.getDeclaredField("descriptor")
        field.isAccessible = true
        val result = FileDescriptor()
        field.setInt(result, fd)
        return result
    }

    private fun env(prefix: File, home: File): Array<String> {
        val entries = ArrayList<String>()
        entries.add("TERM=xterm-256color")
        entries.add("COLORTERM=truecolor")
        entries.add("HOME=${home.path}")
        entries.add("PREFIX=${prefix.path}")
        entries.add("TMPDIR=${File(prefix, "tmp").path}")
        entries.add("PATH=${prefix.path}/bin:/system/bin")
        entries.add("SHELL=${File(prefix, "bin/bash").path}")
        entries.add("LANG=en_US.UTF-8")
        entries.add("TERMUX_VERSION=0.118.0")
        entries.add("DSH_WORKSPACE=${File(home, ".local/share/dsh-geek/root/workspace").path}")
        entries.add("LD_PRELOAD=${File(prefix, "lib/libtermux-exec.so").path}")
        for (key in listOf(
            "ANDROID_ROOT", "ANDROID_DATA", "ANDROID_ART_ROOT", "ANDROID_I18N_ROOT", "ANDROID_TZDATA_ROOT",
            "EXTERNAL_STORAGE",
        )) {
            val value = System.getenv(key)
            if (value != null) entries.add("$key=$value")
        }
        return entries.toTypedArray()
    }

    private fun infoMap(session: Session, withScreen: Boolean): Map<String, Any?> {
        val out = HashMap<String, Any?>()
        out["id"] = session.id
        out["title"] = "bash"
        out["cols"] = session.cols
        out["rows"] = session.rows
        out["state"] = if (session.running) "running" else "exited"
        val code = session.exitCode
        if (code != null) out["exitCode"] = code
        if (withScreen) {
            val snapshot = synchronized(session) {
                session.seq to session.buffer.snapshot()
            }
            out["seq"] = snapshot.first
            out["screenBase64"] = Base64.encodeToString(snapshot.second, Base64.NO_WRAP)
        }
        return out
    }

    private fun finish(session: Session, code: Int) {
        synchronized(session) {
            if (session.finished) return
            session.finished = true
            session.running = false
            session.exitCode = code
        }
        sessions.remove(session.id, session)
        runCatching { session.input?.close() }
        runCatching { session.output?.close() }
        runCatching { PtyJni.close(session.fd) }
        emit("exit", mapOf("id" to session.id, "exitCode" to code))
    }

    private fun startReader(session: Session) {
        Thread({
            val buffer = ByteArray(4096)
            try {
                while (!session.finished) {
                    val read = session.input?.read(buffer) ?: break
                    if (read < 0) break
                    val seq = synchronized(session) {
                        session.buffer.append(buffer, 0, read)
                        session.seq += 1
                        session.seq
                    }
                    emit(
                        "output",
                        mapOf(
                            "id" to session.id,
                            "seq" to seq,
                            "data" to Base64.encodeToString(buffer, 0, read, Base64.NO_WRAP),
                        ),
                    )
                }
            } catch (_: Exception) {
                // PTY closed.
            }
        }, "native-term-reader").apply { isDaemon = true; start() }
    }

    private fun startWaiter(session: Session) {
        Thread({
            val code = try {
                PtyJni.waitFor(session.pid)
            } catch (_: Exception) {
                -1
            }
            finish(session, code)
        }, "native-term-waiter").apply { isDaemon = true; start() }
    }

    fun createAsync(call: MethodCall, result: MethodChannel.Result) {
        val id = call.argument<String>("id")
        if (id.isNullOrEmpty()) {
            result.error("terminal_invalid", "id is required", null)
            return
        }
        val cols = (call.argument<Number>("cols")?.toInt() ?: 80).coerceIn(2, 500)
        val rows = (call.argument<Number>("rows")?.toInt() ?: 24).coerceIn(1, 200)
        val existing = sessions[id]
        if (existing != null) {
            resultSuccess(result, infoMap(existing, withScreen = false))
            return
        }
        Thread({
            try {
                val files = File(FILES)
                val prefix = File(files, "usr")
                val home = File(files, "home")
                val bash = File(prefix, "bin/bash")
                if (!bash.canExecute()) {
                    val context = appContext ?: throw IllegalStateException("Termux bootstrap is unavailable")
                    TermuxInstaller.install(context)
                }
                if (!bash.canExecute()) throw IllegalStateException("Termux bash is unavailable")
                home.mkdirs()
                File(prefix, "tmp").mkdirs()
                val processId = IntArray(1)
                val fd = PtyJni.createSubprocess(
                    bash.path,
                    home.path,
                    arrayOf("-bash"),
                    env(prefix, home),
                    processId,
                    rows,
                    cols,
                )
                if (fd < 0 || processId[0] <= 0) throw IllegalStateException("Unable to start Termux PTY")
                val session = Session(id, bash.path, home.path, fd, processId[0], cols, rows)
                session.input = FileInputStream(fdDescriptor(fd))
                session.output = FileOutputStream(fdDescriptor(fd))
                val raced = sessions.putIfAbsent(id, session)
                if (raced != null) {
                    runCatching { session.input?.close() }
                    runCatching { session.output?.close() }
                    runCatching { PtyJni.close(fd) }
                    runCatching { Os.kill(session.pid, OsConstants.SIGKILL) }
                    resultSuccess(result, infoMap(raced, withScreen = false))
                    return@Thread
                }
                startReader(session)
                startWaiter(session)
                resultSuccess(result, infoMap(session, withScreen = false))
            } catch (error: Throwable) {
                resultError(result, "terminal_create_failed", error)
            }
        }, "native-term-create").apply { isDaemon = true; start() }
    }

    fun attach(id: String): Map<String, Any?>? {
        val session = sessions[id] ?: return null
        return infoMap(session, withScreen = true)
    }

    fun info(id: String): Map<String, Any?>? {
        val session = sessions[id] ?: return null
        return infoMap(session, withScreen = false)
    }

    fun write(id: String, data: String): Boolean {
        val session = sessions[id] ?: return false
        if (!session.running || data.isEmpty()) return false
        synchronized(session.writeLock) {
            return try {
                val output = session.output ?: return false
                output.write(data.toByteArray(StandardCharsets.UTF_8))
                output.flush()
                true
            } catch (_: Exception) {
                false
            }
        }
    }

    fun resize(id: String, cols: Int, rows: Int): Boolean {
        val session = sessions[id] ?: return false
        if (!session.running) return false
        return try {
            val c = cols.coerceIn(2, 500)
            val r = rows.coerceIn(1, 200)
            PtyJni.setWindowSize(session.fd, r, c)
            synchronized(session) {
                session.cols = c
                session.rows = r
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun close(id: String): Boolean {
        val session = sessions.remove(id) ?: return false
        runCatching { Os.kill(session.pid, OsConstants.SIGKILL) }
        Thread({
            // Let the waiter reap and emit the final exit if it can; do not
            // block the Flutter result on the process actually dying.
            runCatching { session.input?.close() }
        }, "native-term-close").apply { isDaemon = true; start() }
        return true
    }
}
