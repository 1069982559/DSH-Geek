package io.github.ccch1mneyyy.dsh_app.runtime

import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files

private var checks = 0

private fun check(condition: Boolean, message: String) {
    checks++
    if (!condition) throw AssertionError(message)
}

private fun tempDir(): File = Files.createTempDirectory("native-profile-smoke.").toFile()

private fun install(
    profile: File,
    templates: NativeProfileStore.Templates,
    waitMs: Long = 1000L,
    pid: Long = 4242L,
    now: Long = 1_700_000_000_000L,
): NativeProfileStore.Result = NativeProfileStore.install(profile, templates, pid, waitMs, { now })

private fun bytes(file: File): ByteArray = file.readBytes()

private fun text(file: File): String = file.readText(StandardCharsets.UTF_8)

private fun countOf(value: String, needle: String): Int {
    var count = 0
    var from = 0
    while (true) {
        val at = value.indexOf(needle, from)
        if (at < 0) return count
        count++
        from = at + needle.length
    }
}

private fun write(file: File, value: String) {
    file.parentFile.mkdirs()
    file.writeText(value, StandardCharsets.UTF_8)
}

private fun expectFailure(message: String, block: () -> Unit) {
    checks++
    try {
        block()
    } catch (_: NativeProfileStore.Failure) {
        return
    }
    throw AssertionError("expected failure: $message")
}

private fun versionTwoPackage(base: ByteArray): ByteArray {
    val old = base.toString(StandardCharsets.UTF_8)
    val line = "        \"@deepseek-ai/dsh-web-app\"\n"
    check(old.contains(line), "fixture package contains web-app")
    return old.replaceFirst(
        line,
        "        \"@deepseek-ai/dsh-web-app\",\n        \"@deepseek-ai/dsh-new-base\"\n",
    ).toByteArray(StandardCharsets.UTF_8)
}

private fun versionTwoPatch(base: ByteArray): ByteArray {
    val old = base.toString(StandardCharsets.UTF_8)
    val port = "    port: 43177\n"
    val wait = "        startupWaitMs: 5000\n"
    val row = "    - id: plugin-inventory\n      name: '@deepseek-ai/dsh-host-plugin-inventory'\n"
    check(old.contains(port) && old.contains(wait) && old.contains(row), "fixture patch anchors")
    val changed = old.replace(port, "    port: 43199\n")
        .replace(wait, "        startupWaitMs: 7000\n")
        .replace(row, row + "    - id: new-controller\n      name: '@deepseek-ai/dsh-new-controller'\n")
    return changed.toByteArray(StandardCharsets.UTF_8)
}

private fun testFirstInstall(templates: NativeProfileStore.Templates) {
    val dir = tempDir()
    try {
        val profile = File(dir, "profile")
        val result = install(profile, templates)
        check(result.updated.toSet() == setOf("package.json", "cordis.patch.yml", "pnpm-workspace.yaml"), "first install updates all three profile files")
        check(!result.backup, "first install needs no backup")
        check(text(File(profile, "package.json")) == templates.packageJson.toString(StandardCharsets.UTF_8), "package template installed")
        check(text(File(profile, "cordis.patch.yml")) == templates.patchYaml.toString(StandardCharsets.UTF_8), "patch template installed")
        check(text(File(profile, "pnpm-workspace.yaml")) == templates.pnpmWorkspace.toString(StandardCharsets.UTF_8), "pnpm workspace template installed")
        check(File(profile, "cordis.yml").isFile, "profile root created")
        check(!File(profile, "package.json.lock").exists(), "profile lock released")
        check(File(profile, ".geek-native-template/template/package.json").isFile, "package baseline saved")
        val before = bytes(File(profile, "package.json")) + bytes(File(profile, "cordis.patch.yml")) + bytes(File(profile, "pnpm-workspace.yaml"))
        val second = install(profile, templates, now = 1_700_000_000_111L)
        check(second.updated.isEmpty() && second.warnings.isEmpty() && !second.backup, "second install is a no-op")
        check(before.contentEquals(bytes(File(profile, "package.json")) + bytes(File(profile, "cordis.patch.yml")) + bytes(File(profile, "pnpm-workspace.yaml"))), "second install leaves bytes unchanged")
    } finally {
        dir.deleteRecursively()
    }
}

private fun testUserEditsSurviveRestart(templates: NativeProfileStore.Templates) {
    val dir = tempDir()
    try {
        val profile = File(dir, "profile")
        install(profile, templates)
        val userPackage = """{
  "name": "dsh-profile-geek-native",
  "private": true,
  "dependencies": {
    "@example/plugin": "1.2.3"
  },
  "dsh": {
    "profile": {
      "bundles": [
        "@deepseek-ai/dsh-base",
        "@deepseek-ai/dsh-web-app",
        "@example/user-bundle",
        "@deepseek-ai/dsh-sdk-app",
        "@deepseek-ai/dsh-sdk-preset"
      ],
      "extra": "keep"
    }
  },
  "unknown": {
    "a": [1, true, null, "x"]
  }
}
"""
        val userPatch = templates.patchYaml.toString(StandardCharsets.UTF_8)
            .replace("    port: 43177\n", "    port: 44000\n") +
            "\n- id: api-remotes\n  disabled: true\n- id: custom-user\n  config:\n    value: 42\n"
        write(File(profile, "package.json"), userPackage)
        write(File(profile, "cordis.patch.yml"), userPatch)
        val result = install(profile, templates, now = 1_700_000_000_222L)
        check(result.updated.isEmpty() && result.warnings.isEmpty() && !result.backup, "restart adopts modified profile without rewriting")
        check(text(File(profile, "package.json")) == userPackage, "package user edits preserved byte-for-byte")
        check(text(File(profile, "cordis.patch.yml")) == userPatch, "patch user edits preserved byte-for-byte")
        val again = install(profile, templates, now = 1_700_000_000_333L)
        check(again.updated.isEmpty() && again.warnings.isEmpty(), "consecutive restart stays a no-op")
        check(text(File(profile, "package.json")) == userPackage, "package stays after repeated restart")
        check(text(File(profile, "cordis.patch.yml")) == userPatch, "patch stays after repeated restart")
    } finally {
        dir.deleteRecursively()
    }
}


private fun testLegacyProfileWithoutStateAdopted(templates: NativeProfileStore.Templates) {
    val dir = tempDir()
    try {
        val profile = File(dir, "profile")
        val userPackage = """{
  "name": "dsh-profile-geek-native",
  "private": true,
  "dependencies": {
    "dsh-context": "0.95.3"
  },
  "dsh": {
    "profile": {
      "bundles": [
        "@deepseek-ai/dsh-base",
        "@deepseek-ai/dsh-sdk-app",
        "@deepseek-ai/dsh-sdk-preset",
        "@deepseek-ai/dsh-web-app"
      ]
    }
  }
}
"""
        val userPatch = templates.patchYaml.toString(StandardCharsets.UTF_8) + "\n- id: legacy-user\n  disabled: true\n"
        write(File(profile, "package.json"), userPackage)
        write(File(profile, "cordis.patch.yml"), userPatch)
        val result = install(profile, templates, now = 1_700_000_001_222L)
        check(result.updated.toSet() == setOf("pnpm-workspace.yaml") && result.warnings.isEmpty() && !result.backup, "legacy profile gains pnpm workspace without rewriting existing files")
        check(text(File(profile, "package.json")) == userPackage, "legacy package preserved on adoption")
        check(text(File(profile, "cordis.patch.yml")) == userPatch, "legacy patch preserved on adoption")
        check(text(File(profile, "pnpm-workspace.yaml")) == templates.pnpmWorkspace.toString(StandardCharsets.UTF_8), "legacy profile gets pnpm workspace")
        check(text(File(profile, ".geek-native-template/template/package.json")) == templates.packageJson.toString(StandardCharsets.UTF_8), "legacy adoption records package baseline")
        val next = NativeProfileStore.Templates(versionTwoPackage(templates.packageJson), versionTwoPatch(templates.patchYaml), templates.pnpmWorkspace)
        val merged = install(profile, next, now = 1_700_000_001_333L)
        check(merged.updated.toSet() == setOf("package.json", "cordis.patch.yml"), "legacy profile merges next template")
        check(text(File(profile, "package.json")).contains("\"dsh-context\": \"0.95.3\""), "legacy dependency survives next template")
        check(text(File(profile, "cordis.patch.yml")).contains("- id: legacy-user"), "legacy patch row survives next template")
        check(text(File(profile, "cordis.patch.yml")).contains("startupWaitMs: 7000"), "template update applied after adoption")
    } finally {
        dir.deleteRecursively()
    }
}

private fun testTemplateUpdateUntouched(templates: NativeProfileStore.Templates) {
    val dir = tempDir()
    try {
        val profile = File(dir, "profile")
        install(profile, templates)
        val next = NativeProfileStore.Templates(versionTwoPackage(templates.packageJson), versionTwoPatch(templates.patchYaml), templates.pnpmWorkspace)
        val result = install(profile, next, now = 1_700_000_000_444L)
        check(result.updated.toSet() == setOf("package.json", "cordis.patch.yml"), "untouched profile receives template update")
        check(result.backup, "template update keeps backup")
        check(text(File(profile, "package.json")) == next.packageJson.toString(StandardCharsets.UTF_8), "package template update applied")
        check(text(File(profile, "cordis.patch.yml")) == next.patchYaml.toString(StandardCharsets.UTF_8), "patch template update applied")
        check(text(File(profile, ".geek-native-template/backup/package.json")) == templates.packageJson.toString(StandardCharsets.UTF_8), "package backup holds prior template")
        check(text(File(profile, ".geek-native-template/backup/cordis.patch.yml")) == templates.patchYaml.toString(StandardCharsets.UTF_8), "patch backup holds prior template")
        val second = install(profile, next, now = 1_700_000_000_555L)
        check(second.updated.isEmpty() && second.warnings.isEmpty(), "template update is idempotent")
    } finally {
        dir.deleteRecursively()
    }
}

private fun testTemplateUpdateMergesUserEdits(templates: NativeProfileStore.Templates) {
    val dir = tempDir()
    try {
        val profile = File(dir, "profile")
        install(profile, templates)
        val userPackage = """{
  "name": "dsh-profile-geek-native",
  "private": true,
  "dependencies": {
    "@example/plugin": "1.2.3"
  },
  "dsh": {
    "profile": {
      "bundles": [
        "@deepseek-ai/dsh-base",
        "@deepseek-ai/dsh-web-app",
        "@example/user-bundle",
        "@deepseek-ai/dsh-sdk-app",
        "@deepseek-ai/dsh-sdk-preset"
      ],
      "extra": "keep"
    }
  },
  "unknown": {
    "a": [1, true, null, "x"]
  }
}
"""
        val pluginRow = """    - id: plugin-inventory
      name: '@deepseek-ai/dsh-host-plugin-inventory'
"""
        val userPatch = (templates.patchYaml.toString(StandardCharsets.UTF_8)
            .replace("    port: 43177\n", "    port: 44000\n")
            .replace(pluginRow, "")) + "\n- id: api-remotes\n  disabled: true\n- id: custom-user\n  config:\n    enabled: true\n"
        write(File(profile, "package.json"), userPackage)
        write(File(profile, "cordis.patch.yml"), userPatch)
        val next = NativeProfileStore.Templates(versionTwoPackage(templates.packageJson), versionTwoPatch(templates.patchYaml), templates.pnpmWorkspace)
        val result = install(profile, next, now = 1_700_000_000_666L)
        check(result.updated.toSet() == setOf("package.json", "cordis.patch.yml"), "both files merged for template update")
        check(result.backup, "merge backs up user files")
        check(text(File(profile, ".geek-native-template/backup/package.json")) == userPackage, "backup preserves prior user package")
        check(text(File(profile, ".geek-native-template/backup/cordis.patch.yml")) == userPatch, "backup preserves prior user patch")
        val mergedPackage = text(File(profile, "package.json"))
        check(mergedPackage.contains("\"@example/plugin\": \"1.2.3\""), "dependency kept during template update")
        check(mergedPackage.contains("\"@example/user-bundle\""), "user bundle kept during template update")
        check(mergedPackage.contains("\"@deepseek-ai/dsh-new-base\""), "new template bundle added")
        check(mergedPackage.contains("\"unknown\""), "unknown package field kept")
        check(mergedPackage.indexOf("\"@deepseek-ai/dsh-base\"") < mergedPackage.indexOf("\"@deepseek-ai/dsh-web-app\""), "user bundle order prefix kept")
        check(mergedPackage.indexOf("\"@deepseek-ai/dsh-web-app\"") < mergedPackage.indexOf("\"@deepseek-ai/dsh-new-base\""), "new template bundle inserted in template position")
        check(mergedPackage.indexOf("\"@deepseek-ai/dsh-new-base\"") < mergedPackage.indexOf("\"@example/user-bundle\""), "user bundle still follows its predecessor")
        check(mergedPackage.indexOf("\"@example/user-bundle\"") < mergedPackage.indexOf("\"@deepseek-ai/dsh-sdk-app\""), "user order suffix kept")
        check(countOf(mergedPackage, "\"@deepseek-ai/dsh-new-base\"") == 1, "new template bundle inserted once")

        val mergedPatch = text(File(profile, "cordis.patch.yml"))
        check(mergedPatch.contains("    port: 44000\n"), "user port conflict wins")
        check(!mergedPatch.contains("    port: 43199\n"), "template port conflict not applied")
        check(mergedPatch.contains("        startupWaitMs: 7000\n"), "unmodified built-in config updated")
        check(mergedPatch.contains("    - id: new-controller\n"), "new built-in row inserted")
        check(countOf(mergedPatch, "- id: new-controller") == 1, "new built-in row inserted once")
        check(mergedPatch.contains("- id: api-remotes\n  disabled: true\n"), "user top-level disabled row kept")
        check(mergedPatch.contains("- id: custom-user\n"), "user custom row kept")
        check(!mergedPatch.contains("id: plugin-inventory"), "user-removed nested row not resurrected")
        check(countOf(mergedPatch, "- id: webserver") == 1, "no duplicate webserver entry")
        check(countOf(mergedPatch, "- id: api-remotes") == 2, "nested and top-level api-remotes rows both present")
        check(result.warnings.any { it.contains("webserver") }, "port conflict reported")
        val snapshot = mergedPackage + "\n" + mergedPatch
        val second = install(profile, next, now = 1_700_000_000_777L)
        check(second.updated.isEmpty() && second.warnings.isEmpty() && !second.backup, "merged profile is stable on next restart")
        check((text(File(profile, "package.json")) + "\n" + text(File(profile, "cordis.patch.yml"))) == snapshot, "merged profile bytes stay stable")
    } finally {
        dir.deleteRecursively()
    }
}

private fun testRemovedPluginStaysRemoved(templates: NativeProfileStore.Templates) {
    val dir = tempDir()
    try {
        val profile = File(dir, "profile")
        install(profile, templates)
        val packageValue = templates.packageJson.toString(StandardCharsets.UTF_8)
            .replace("        \"@deepseek-ai/dsh-sdk-preset\",\n", "")
        val patchValue = templates.patchYaml.toString(StandardCharsets.UTF_8)
            .replace("""- id: connection
  inject: []
  config:
    trustedHosts: []
""", "")
        write(File(profile, "package.json"), packageValue)
        write(File(profile, "cordis.patch.yml"), patchValue)
        val nextPackage = versionTwoPackage(templates.packageJson).toString(StandardCharsets.UTF_8)
        val nextPatch = versionTwoPatch(templates.patchYaml).toString(StandardCharsets.UTF_8)
            .replace("""- id: connection
  inject: []
  config:
    trustedHosts: []
""", """- id: connection
  inject: []
  config:
    trustedHosts: [example.invalid]
""")
        val next = NativeProfileStore.Templates(
            nextPackage.toByteArray(StandardCharsets.UTF_8),
            nextPatch.toByteArray(StandardCharsets.UTF_8),
            templates.pnpmWorkspace,
        )
        val result = install(profile, next, now = 1_700_000_000_888L)
        val mergedPackage = text(File(profile, "package.json"))
        check(!mergedPackage.contains("@deepseek-ai/dsh-sdk-preset"), "removed base bundle stays removed")
        check(mergedPackage.contains("@deepseek-ai/dsh-new-base"), "new template bundle still added")
        val mergedPatch = text(File(profile, "cordis.patch.yml"))
        check(!mergedPatch.contains("- id: connection"), "removed built-in patch entry stays removed")
        check(result.warnings.any { it.contains("connection") }, "template change to user-removed entry reported")
    } finally {
        dir.deleteRecursively()
    }
}

private fun testPnpmWorkspacePreserved(templates: NativeProfileStore.Templates) {
    val dir = tempDir()
    try {
        val profile = File(dir, "profile")
        install(profile, templates)
        val custom = "# user pnpm settings\npackages:\n  - .\n\nnodeLinker: hoisted\nautoInstallPeers: false\nallowBuilds:\n  esbuild: true\n"
        write(File(profile, "pnpm-workspace.yaml"), custom)
        val result = install(profile, templates, now = 1_700_000_000_333L)
        check(result.updated.isEmpty() && result.warnings.isEmpty() && !result.backup, "existing pnpm workspace is adopted without rewriting")
        check(text(File(profile, "pnpm-workspace.yaml")) == custom, "custom pnpm workspace stays byte-for-byte")
        File(profile, "pnpm-workspace.yaml").delete()
        val restored = install(profile, templates, now = 1_700_000_000_444L)
        check(restored.updated == listOf("pnpm-workspace.yaml"), "missing pnpm workspace is installed")
        check(text(File(profile, "pnpm-workspace.yaml")) == templates.pnpmWorkspace.toString(StandardCharsets.UTF_8), "missing pnpm workspace gets template")
    } finally {
        dir.deleteRecursively()
    }
}

private fun testCorruptProfilePreservedWithoutBackup(templates: NativeProfileStore.Templates) {
    val dir = tempDir()
    try {
        val profile = File(dir, "profile")
        write(File(profile, "package.json"), "{ broken")
        expectFailure("broken package.json") { install(profile, templates) }
        check(text(File(profile, "package.json")) == "{ broken", "broken package original preserved")
        check(!File(profile, "package.json.lock").exists(), "lock removed after failure")
        check(!File(profile, ".geek-native-template/template/package.json").exists(), "no fabricated baseline for broken profile")

        val profile2 = File(dir, "profile2")
        install(profile2, templates)
        write(File(profile2, "cordis.patch.yml"), "not: a sequence\n")
        expectFailure("broken cordis.patch.yml") { install(profile2, templates) }
        check(text(File(profile2, "cordis.patch.yml")) == "not: a sequence\n", "broken patch original preserved")
        check(text(File(profile2, "package.json")) == templates.packageJson.toString(StandardCharsets.UTF_8), "valid package untouched")
    } finally {
        dir.deleteRecursively()
    }
}

private fun testCorruptProfileRecoversFromBackup(templates: NativeProfileStore.Templates) {
    val dir = tempDir()
    try {
        val profile = File(dir, "profile")
        install(profile, templates)
        val next = NativeProfileStore.Templates(versionTwoPackage(templates.packageJson), versionTwoPatch(templates.patchYaml), templates.pnpmWorkspace)
        install(profile, next, now = 1_700_000_000_999L)
        check(File(profile, ".geek-native-template/backup/package.json").isFile, "backup exists for recovery test")
        write(File(profile, "package.json"), "{ broken")
        val result = install(profile, next, now = 1_700_000_001_111L)
        check(result.recovered.contains("package.json"), "corrupt package reported recovered")
        check(result.warnings.any { it.contains("restored backup") }, "corruption recovery reported")
        val recoveredText = text(File(profile, "package.json"))
        check(recoveredText.trim().startsWith("{") && recoveredText.contains("\"dsh-profile-geek-native\""), "recovered package is valid")
        val corruptCopies = File(profile, ".geek-native-template/corrupt").listFiles()?.filter { it.name.startsWith("package.json.") }.orEmpty()
        check(corruptCopies.any { it.readText() == "{ broken" }, "corrupt original copy retained")
    } finally {
        dir.deleteRecursively()
    }
}

private fun testLockContentionAndStaleTakeover(templates: NativeProfileStore.Templates) {
    val dir = tempDir()
    try {
        val profile = File(dir, "profile")
        profile.mkdirs()
        val lock = File(profile, "package.json.lock")
        val selfPid = File("/proc/self").canonicalFile.name.toLong()
        write(lock, "$selfPid\n")
        expectFailure("live lock contention") { install(profile, templates, waitMs = 120L, pid = 7777L) }
        check(lock.isFile, "another writer lock not removed")
        check(!File(profile, "package.json").exists(), "contended profile not written")
        lock.delete()

        write(lock, "2147483000\n")
        val result = install(profile, templates, waitMs = 1000L, pid = 7777L)
        check(result.updated.toSet() == setOf("package.json", "cordis.patch.yml", "pnpm-workspace.yaml"), "stale lock taken over")
        check(!lock.exists(), "owned lock released")
    } finally {
        dir.deleteRecursively()
    }
}

fun main(args: Array<String>) {
    require(args.size == 1) { "usage: NativeProfileStoreTestKt <single-apk-dir>" }
    val root = File(args[0])
    val templates = NativeProfileStore.Templates(
        File(root, "native-rpc/profile/package.json").readBytes(),
        File(root, "native-rpc/profile/cordis.patch.yml").readBytes(),
        File(root, "native-rpc/profile/pnpm-workspace.yaml").readBytes(),
    )
    testFirstInstall(templates)
    testUserEditsSurviveRestart(templates)
    testPnpmWorkspacePreserved(templates)
    testLegacyProfileWithoutStateAdopted(templates)
    testTemplateUpdateUntouched(templates)
    testTemplateUpdateMergesUserEdits(templates)
    testRemovedPluginStaysRemoved(templates)
    testCorruptProfilePreservedWithoutBackup(templates)
    testCorruptProfileRecoversFromBackup(templates)
    testLockContentionAndStaleTakeover(templates)
    println("native-profile-smoke: PASS ($checks checks)")
}
