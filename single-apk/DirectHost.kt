package io.github.ccch1mneyyy.dsh_app.runtime

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.os.Process as AndroidProcess
import android.system.Os
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit

/** Only used inside the private DshService's V17 TermuxEngine worker. */
internal object DirectHost {
    fun storage(context: Context): File {
        val files = File("/data/data/com.termux/files")
        val uid = AndroidProcess.myUid()
        if (context.packageName != "com.termux" || context.applicationInfo.uid != uid || uid < 10000 ||
            !Files.isSameFile(context.filesDir.toPath(), files.toPath()) || Os.stat(files.path).st_uid != uid)
            throw TermuxEngine.Failure("Termux engine requires primary-user app storage")
        return files
    }

    fun start(context: Context, script: String, port: Int, peer: String, proof: String): Process {
        val files = storage(context)
        val prefix = File(files, "usr")
        val home = File(files, "home")
        val uid = AndroidProcess.myUid()
        val root = prefix.toPath().toRealPath()
        if (!root.startsWith(files.toPath().toRealPath()) || !home.isDirectory ||
            !home.toPath().toRealPath().startsWith(files.toPath().toRealPath()))
            throw TermuxEngine.Failure("Termux prefix or HOME unavailable")
        fun required(path: String, executable: Boolean = false): File {
            val file = File(prefix, path)
            if (!file.isFile || !file.canRead() || (executable && !file.canExecute()) ||
                !file.toPath().toRealPath().startsWith(root) || Os.stat(file.path).st_uid != uid)
                throw TermuxEngine.Failure("Termux engine dependency unavailable: $path")
            return file
        }
        val node = required("bin/node", true)
        val setpriv = required("bin/setpriv", true)
        val pkg = "lib/dsh-termux"
        val metadata = JSONObject(required("$pkg/package.json").readText())
        if (metadata.optString("name") != "dsh-termux" || metadata.optString("version") != ProvisionRuntime.EXPECTED_ENGINE)
            throw TermuxEngine.Failure("Unexpected Termux DSH package; expected ${ProvisionRuntime.EXPECTED_ENGINE}")
        required("$pkg/lib/bin.js")
        required("$pkg/node_modules/node-pty/package.json")
        prepareStorage(context, home)

        // setpriv execs Node without changing uid. Check ppid after prctl to cover
        // parent death before the signal was armed. The pinned JS owns the PTY group.
        val guard = "if (process.ppid !== ${AndroidProcess.myPid()}) process.exit(1);\n"
        return ProcessBuilder(setpriv.path, "--pdeathsig", "TERM", node.path, "-e", guard + script,
            port.toString(), peer, proof).directory(home).apply {
            environment().apply {
                clear()
                put("HOME", home.path); put("PREFIX", prefix.path); put("PATH", "$prefix/bin:/system/bin")
                put("TMPDIR", "$prefix/tmp"); put("SHELL", "$prefix/bin/bash"); put("LANG", "en_US.UTF-8")
            }
            val nullFile = File("/dev/null")
            redirectInput(nullFile); redirectOutput(nullFile); redirectError(nullFile)
        }.start()
    }

    private const val STORAGE_PATH = "/sdcard"

    private fun storageGranted(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && Environment.isExternalStorageManager()) return true
        val write = context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        return write && (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || Environment.isExternalStorageLegacy())
    }

    private fun prepareStorage(context: Context, home: File) {
        if (!storageGranted(context) || !File(STORAGE_PATH).canRead()) return
        val dir = File(home, "storage")
        if (!dir.isDirectory && !dir.mkdirs()) return
        val links = mapOf(
            "shared" to STORAGE_PATH,
            "downloads" to STORAGE_PATH + "/Download",
            "documents" to STORAGE_PATH + "/Documents",
            "dcim" to STORAGE_PATH + "/DCIM",
            "pictures" to STORAGE_PATH + "/Pictures",
            "music" to STORAGE_PATH + "/Music",
            "movies" to STORAGE_PATH + "/Movies",
        )
        for ((name, target) in links) {
            val link = File(dir, name)
            try {
                if (Files.isSymbolicLink(link.toPath())) {
                    if (Files.readSymbolicLink(link.toPath()).toString() == target) continue
                    Files.delete(link.toPath())
                } else if (link.exists()) {
                    continue
                }
                Os.symlink(target, link.path)
            } catch (_: Exception) {
            }
        }
    }

    // Called only by the owner worker, not on the UI/stop thread. Do not release
    // V17's launch ownership until this specific Process has exited.
    fun reap(child: Process) {
        child.destroy()
        if (!child.waitFor(7, TimeUnit.SECONDS)) child.destroyForcibly()
        child.waitFor()
    }
}
