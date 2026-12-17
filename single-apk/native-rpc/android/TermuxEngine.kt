package io.github.ccch1mneyyy.dsh_app.runtime

import android.content.Context
import android.os.SystemClock
import android.util.Log
import java.io.File
import java.io.IOException

/** GEEK native seam: one engine child, stdio JSON-RPC owned by [NativeHostProcess]. */
internal class TermuxEngine {
    class Failure(message: String) : IOException(message)

    @Volatile var closed = false
        private set
    private var child: Process? = null

    @Synchronized fun close() {
        if (closed) return
        closed = true
        NativeHostProcess.stop()
    }

    fun run(context: Context, ready: (Int, String) -> Unit) {
        NativeTerminal.setContext(context)
        if (closed) return
        val startupBegin = SystemClock.elapsedRealtime()
        val process = try {
            NativeHostProcess.start(context).also { child = it }
        } catch (error: Failure) {
            throw error
        } catch (error: Exception) {
            throw Failure("Termux native engine startup failed: ${error.message ?: error.javaClass.simpleName}")
        }
        val startupSpawned = SystemClock.elapsedRealtime()
        if (closed) {
            NativeHostProcess.stop()
            return
        }
        // The controller uses the port as the browser-reachable OAuth callback
        // origin and the browser launch URL; the geek-native profile binds its
        // loopback webserver there and publishes its authenticated launch token
        // to web-token.txt once the web surface has settled.
        val tokenFile = File(File(DirectHost.storage(context), "home/.local/share/dsh-geek/engine"), "web-token.txt")
        var token = "native"
        var polls = 0
        var tokenReady = false
        val deadline = System.currentTimeMillis() + 15_000
        while (!closed && System.currentTimeMillis() < deadline) {
            polls++
            val value = try { if (tokenFile.isFile) tokenFile.readText().trim() else "" } catch (_: Exception) { "" }
            if (value.isNotEmpty()) {
                token = value
                tokenReady = true
                break
            }
            try { Thread.sleep(50) } catch (_: InterruptedException) { break }
        }
        if (closed) return
        val startupToken = SystemClock.elapsedRealtime()
        Log.i("DshStartup", "host wait_token=${startupToken - startupSpawned}ms polls=$polls token_ready=$tokenReady total=${startupToken - startupBegin}ms")
        ready(ACCOUNT_CALLBACK_PORT, token)
        try {
            process.waitFor()
        } catch (_: InterruptedException) {
            close()
        }
    }

    companion object {
        /** Loopback port the geek-native profile's OAuth callback webserver binds. */
        const val ACCOUNT_CALLBACK_PORT = 43177

        private var selection: Boolean? = null

        @Synchronized fun enabled(context: Context): Boolean {
            NativeTerminal.setContext(context)
            return selection ?: true.also { selection = it }
        }
    }
}
