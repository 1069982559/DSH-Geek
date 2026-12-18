package io.github.ccch1mneyyy.dsh_app.runtime

import android.util.Log
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel

/** Minimal MethodChannel interception installed into the donor RuntimePlugin. */
internal object NativeBridge {
    private const val TAG = "DshNative"

    @JvmStatic
    fun dispatch(methods: MethodChannel?, call: MethodCall, result: MethodChannel.Result): Boolean {
        return when (call.method) {
            "nativeSend" -> {
                if (methods != null) NativeHostProcess.attachChannel(methods)
                val line = call.argument<String>("line")
                if (line == null || line.isEmpty()) {
                    result.error("native_rpc_invalid", "line is required", null)
                } else {
                    result.success(NativeHostProcess.send(line))
                }
                true
            }
            "nativeLogs" -> {
                result.success(NativeHostProcess.logs())
                true
            }
            "nativeMetrics" -> {
                result.success(NativeHostProcess.metrics())
                true
            }
            "nativePing" -> {
                result.success(true)
                true
            }
            "nativeTerminalCreate" -> {
                NativeTerminal.attachChannel(methods)
                NativeTerminal.createAsync(call, result)
                true
            }
            "nativeTerminalAttach" -> {
                NativeTerminal.attachChannel(methods)
                val id = call.argument<String>("id")
                result.success(if (id == null) null else NativeTerminal.attach(id))
                true
            }
            "nativeTerminalInfo" -> {
                NativeTerminal.attachChannel(methods)
                val id = call.argument<String>("id")
                result.success(if (id == null) null else NativeTerminal.info(id))
                true
            }
            "nativeTerminalWrite" -> {
                NativeTerminal.attachChannel(methods)
                val id = call.argument<String>("id")
                val data = call.argument<String>("data")
                result.success(id != null && data != null && NativeTerminal.write(id, data))
                true
            }
            "nativeTerminalResize" -> {
                NativeTerminal.attachChannel(methods)
                val id = call.argument<String>("id")
                val cols = call.argument<Number>("cols")?.toInt()
                val rows = call.argument<Number>("rows")?.toInt()
                result.success(id != null && cols != null && rows != null && NativeTerminal.resize(id, cols, rows))
                true
            }
            "nativeTerminalClose" -> {
                NativeTerminal.attachChannel(methods)
                val id = call.argument<String>("id")
                result.success(id != null && NativeTerminal.close(id))
                true
            }
            else -> {
                if (call.method.startsWith("native")) Log.w(TAG, "unknown native method ${call.method}")
                false
            }
        }
    }
}
