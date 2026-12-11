package io.github.ccch1mneyyy.dsh_app.runtime

import android.content.Context
import android.os.Process as AndroidProcess
import android.util.Log
import com.termux.app.TermuxInstaller
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS

internal object ProvisionRuntime {
    fun prepare(context: Context, spawn: (ProcessBuilder) -> Process) {
        val files = DirectHost.storage(context)
        val prefix = File(files, "usr")
        // Do not upgrade or replace an existing engine, including the v18 guest install.
        if (Files.exists(File(prefix, "lib/dsh-termux").toPath(), NOFOLLOW_LINKS)) return
        var phase = "bootstrap"
        try {
            TermuxInstaller.install(context)
            val home = File(files, "home")
            val script = context.assets.open("single-apk/install.bash").bufferedReader().use { it.readText() }
            val tmp = File(prefix, "tmp").also { check(it.isDirectory || it.mkdir()) }
            val seam = File(tmp, "dsh-seam.tar.gz")
            context.assets.open("single-apk/seam.tar.gz").use { input ->
                seam.outputStream().use { output -> input.copyTo(output) }
            }
            val exec = File(prefix, "lib/libtermux-exec.so")
            val builder = ProcessBuilder(File(context.applicationInfo.nativeLibraryDir, "libdsh-provision.so").path,
                AndroidProcess.myPid().toString(), File(files, ".dsh-provision.lock").path,
                File(prefix, "bin/bash").path, "--noprofile", "--norc", "-c", script).directory(home)
            val env = builder.environment()
            val android = env.filterKeys { it in setOf("ANDROID_ROOT", "ANDROID_DATA", "ANDROID_ART_ROOT",
                "ANDROID_I18N_ROOT", "ANDROID_TZDATA_ROOT") }
            env.clear()
            env.putAll(android)
            env.putAll(mapOf("HOME" to home.path, "PREFIX" to prefix.path, "TMPDIR" to tmp.path,
                "PATH" to "${prefix.path}/bin:/system/bin", "LANG" to "C", "SHELL" to File(prefix, "bin/bash").path, "DSH_SEAM_TAR" to seam.path))
            // The supervisor itself has no Termux library dependencies. Only Bash and its children use the shim.
            if (exec.isFile) env["DSH_PROVISION_EXEC"] = exec.path
            val nullFile = File("/dev/null")
            builder.redirectInput(nullFile).redirectError(nullFile)
            phase = "installer launch"
            val child = spawn(builder)
            try {
                val phases = setOf("repository", "package repair", "package upgrade", "runtime packages",
                    "artifacts", "android patches", "runtime check", "publish", "complete")
                child.inputStream.bufferedReader().useLines { lines ->
                    lines.forEach { line ->
                        if (line in phases) {
                            phase = line
                            Log.i("DshProvision", "Termux setup: $phase")
                        }
                    }
                }
                val rc = child.waitFor()
                if (rc != 0) throw TermuxEngine.Failure(when (rc) {
                    73 -> "Previous Termux setup is still stopping; retry shortly"
                    124 -> "Termux setup timed out during $phase; retry with a working network connection"
                    else -> "Termux setup failed during $phase (exit $rc); check network or package availability and retry"
                })
            } finally {
                if (child.isAlive) DirectHost.reap(child)
            }
        } catch (e: TermuxEngine.Failure) {
            throw e
        } catch (e: Exception) {
            throw TermuxEngine.Failure("Termux setup failed during $phase (${e.javaClass.simpleName})")
        } catch (e: LinkageError) {
            throw TermuxEngine.Failure("Termux bootstrap library could not be loaded")
        }
    }
}
