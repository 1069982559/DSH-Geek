package io.github.ccch1mneyyy.dsh_app.runtime

import android.content.Context
import android.os.Process as AndroidProcess
import android.util.Log
import com.termux.app.TermuxInstaller
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS

internal object ProvisionRuntime {
    const val EXPECTED_ENGINE = "0.3.0-rc.2-termux.2"

    private val bridgePattern = Regex("dsh-[a-z]+-bridge")
    private val deletionPattern = Regex("^dsh-[a-z]+-deletion\\.mjs$")

    private fun findLegacyBridges(engine: File): List<File> =
        File(engine, "node_modules").listFiles()?.filter {
            it.isDirectory && bridgePattern.matches(it.name) && it.name != "dsh-geek-bridge"
        }.orEmpty()

    private fun findLegacyDeletions(engine: File): List<File> =
        File(engine, "node_modules/@deepseek-ai/dsh-session-persistence-jsonl/lib").listFiles()?.filter {
            it.isFile && deletionPattern.matches(it.name) && it.name != "dsh-geek-deletion.mjs"
        }.orEmpty()

    private fun repairSeam(context: Context, prefix: File, engine: File, spawn: (ProcessBuilder) -> Process) {
        val bridge = File(engine, "node_modules/dsh-geek-bridge")
        val configSource = File(bridge, "lib/config-source.js")
        val editor = File(engine, "node_modules/@deepseek-ai/dsh-config-editor/lib/index.js")
        val legacyBridges = findLegacyBridges(engine)
        val legacyDeletions = findLegacyDeletions(engine)
        val webPatch = File(engine, "node_modules/@deepseek-ai/dsh-web-app/cordis.patch.yml")
        val webText = runCatching { if (webPatch.isFile) webPatch.readText() else "" }.getOrDefault("")
        val needsBridgeMigration = webText.contains("bridge") && !webText.contains("dsh-geek-bridge")
        val migrating = legacyBridges.isNotEmpty() || legacyDeletions.isNotEmpty() || needsBridgeMigration
        val needsRepair = migrating || !configSource.isFile || !editor.isFile ||
            runCatching { !editor.readText().contains("dshGeekAsyncChange") }.getOrDefault(true)
        if (!needsRepair) return
        val tmp = File(prefix, "tmp").also { check(it.isDirectory || it.mkdir()) }
        val seam = File(tmp, "dsh-seam-repair.tar.gz")
        context.assets.open("single-apk/seam.tar.gz").use { input ->
            seam.outputStream().use { output -> input.copyTo(output) }
        }
        try {
            val tar = File(prefix, "bin/tar")
            check(tar.isFile) { "Termux tar is unavailable for the engine repair" }
            val builder = ProcessBuilder(listOf(tar.path, "-xzf", seam.path, "-C", engine.path))
            builder.environment().apply {
                clear()
                put("HOME", File(prefix.parentFile, "home").path)
                put("PREFIX", prefix.path)
                put("TMPDIR", tmp.path)
                put("PATH", "${prefix.path}/bin:/system/bin")
                put("LD_LIBRARY_PATH", "${prefix.path}/lib")
            }
            builder.redirectError(File("/dev/null"))
            val child = spawn(builder)
            val rc = child.waitFor()
            if (rc == 0) {
                File(engine, "append.patch.yml").delete()
                if (migrating) {
                    legacyBridges.forEach { it.deleteRecursively() }
                    legacyDeletions.forEach { it.delete() }
                    if (webPatch.isFile) {
                        val text = webPatch.readText()
                        val patched = text.replace(bridgePattern, "dsh-geek-bridge")
                        if (patched != text) webPatch.writeText(patched)
                    }
                }
            }
            val repaired = rc == 0 && configSource.isFile && editor.isFile &&
                findLegacyBridges(engine).isEmpty() && findLegacyDeletions(engine).isEmpty() &&
                runCatching { editor.readText().contains("dshGeekAsyncChange") }.getOrDefault(false)
            check(repaired) { "Termux engine repair failed (exit $rc); clear app data and reprovision" }
        } finally {
            seam.delete()
        }
    }

    private fun migrateLegacyData(files: File) {
        val home = File(files, "home")
        val share = File(home, ".local/share")
        val current = File(share, "dsh-geek")
        val legacy = share.listFiles()?.firstOrNull {
            it.isDirectory && it.name != current.name && it.name.startsWith("dsh-") &&
                File(it, "engine").isDirectory
        }
        if (legacy != null && !File(current, "engine").isDirectory) {
            share.mkdirs()
            if (!current.exists()) {
                if (!legacy.renameTo(current)) {
                    legacy.copyRecursively(current, overwrite = false)
                    legacy.deleteRecursively()
                }
            } else {
                // The app creates share/dsh-geek before the engine starts (cordis.patch.yml),
                // so merge the legacy tree without overwriting the fresh files.
                fun merge(old: File, target: File) {
                    if (old.isDirectory) {
                        if (!target.exists()) {
                            target.parentFile?.mkdirs()
                            if (!old.renameTo(target)) {
                                old.copyRecursively(target, overwrite = false)
                                old.deleteRecursively()
                            }
                            return
                        }
                        if (!target.isDirectory) return
                        old.listFiles()?.forEach { child -> merge(child, File(target, child.name)) }
                        if (old.list()?.isEmpty() == true) old.delete()
                    } else if (!target.exists()) {
                        target.parentFile?.mkdirs()
                        if (!old.renameTo(target)) {
                            old.copyTo(target, overwrite = false)
                            old.delete()
                        }
                    }
                }
                legacy.listFiles()?.forEach { child -> merge(child, File(current, child.name)) }
                legacy.deleteRecursively()
            }
        }
        fun moveDir(old: File, target: File) {
            if (old.isDirectory && !target.exists()) {
                target.parentFile?.mkdirs()
                if (!old.renameTo(target)) {
                    old.copyRecursively(target, overwrite = false)
                    old.deleteRecursively()
                }
            }
        }
        fun moveSibling(parent: File, targetName: String) {
            val target = File(parent, targetName)
            if (target.exists()) return
            val old = parent.listFiles()?.firstOrNull {
                it.isDirectory && it.name != targetName && it.name.startsWith("dsh-")
            } ?: return
            moveDir(old, target)
        }
        moveSibling(File(current, "engine"), "dsh-geek")
        moveSibling(File(current, "engine/root/.dsh"), "dsh-geek")
        moveSibling(File(home, ".dsh"), "dsh-geek")
        File(current, "engine/profiles/geek-native/node_modules").listFiles()?.filter {
            it.isDirectory && it.name.startsWith("@dsh-") && it.name != "@dsh-geek"
        }?.forEach { it.deleteRecursively() }
    }

    private fun installNativeProfile(context: Context, files: File) {
        val dshHome = File(files, "home/.local/share/dsh-geek/engine")
        val profile = File(dshHome, "profiles/geek-native")
        val plugin = File(profile, "node_modules/@dsh-geek/native-rpc")
        fun put(asset: String, target: File) {
            val parent = target.parentFile ?: throw TermuxEngine.Failure("Native profile path is invalid")
            parent.mkdirs()
            val partial = File(parent, ".${target.name}.part")
            partial.delete()
            context.assets.open(asset).use { input ->
                partial.outputStream().use { output -> input.copyTo(output) }
            }
            check(partial.isFile && partial.length() > 0) { "Embedded $asset is empty" }
            target.delete()
            check(partial.renameTo(target)) { "Embedded $asset could not be published" }
        }
        put("single-apk/geek-native/package.json", File(profile, "package.json"))
        put("single-apk/geek-native/cordis.patch.yml", File(profile, "cordis.patch.yml"))
        put("single-apk/geek-native/node_modules/@dsh-geek/native-rpc/package.json", File(plugin, "package.json"))
        put("single-apk/geek-native/node_modules/@dsh-geek/native-rpc/lib/index.js", File(plugin, "lib/index.js"))
        put("single-apk/geek-native/node_modules/@dsh-geek/native-rpc/bin/abwrap", File(plugin, "bin/abwrap"))
        check(File(plugin, "bin/abwrap").setExecutable(true, true)) { "Embedded abwrap could not be made executable" }
        put("single-apk/geek-native/node_modules/@dsh-geek/native-rpc/third_party/abwrap/LICENSE", File(plugin, "third_party/abwrap/LICENSE"))
        put("single-apk/geek-native/node_modules/@dsh-geek/native-rpc/third_party/abwrap/NOTICE.md", File(plugin, "third_party/abwrap/NOTICE.md"))
        val root = File(profile, "cordis.yml")
        if (!root.isFile) root.writeText("# dsh profile root\n[]\n")
    }

    fun prepare(context: Context, spawn: (ProcessBuilder) -> Process) {
        val files = DirectHost.storage(context)
        migrateLegacyData(files)
        installNativeProfile(context, files)
        val prefix = File(files, "usr")
        // Do not upgrade or replace an existing engine, including the v18 guest install.
        val engine = File(prefix, "lib/dsh-termux")
        // An engine of another version is replaced in place; the app's DSH_HOME data stays outside it.
        val current = runCatching {
            val meta = JSONObject(File(engine, "package.json").readText())
            meta.optString("name") + ":" + meta.optString("version")
        }.getOrDefault("")
        if (Files.exists(engine.toPath(), NOFOLLOW_LINKS) && current == "dsh-termux:$EXPECTED_ENGINE") {
            try {
                repairSeam(context, prefix, engine, spawn)
            } catch (e: TermuxEngine.Failure) {
                throw e
            } catch (e: Exception) {
                throw TermuxEngine.Failure("Termux engine repair failed (${e.javaClass.simpleName})")
            }
            return
        }
        var phase = "bootstrap"
        try {
            TermuxInstaller.install(context)
            val home = File(files, "home")
            val script = context.assets.open("single-apk/install.bash").bufferedReader().use { it.readText() }
            val tmp = File(prefix, "tmp").also { check(it.isDirectory || it.mkdir()) }
            val artifacts = File(tmp, "local-artifacts").also { check(it.isDirectory || it.mkdirs()) }
            for (name in listOf("dsh.tgz")) {
                val target = File(artifacts, name)
                val partial = File(artifacts, ".$name.part")
                partial.delete()
                context.assets.open("single-apk/artifacts/$name").use { input ->
                    partial.outputStream().use { output -> input.copyTo(output) }
                }
                check(partial.isFile && partial.length() > 0) { "Embedded $name is empty" }
                target.delete()
                check(partial.renameTo(target)) { "Embedded $name could not be published" }
            }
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
