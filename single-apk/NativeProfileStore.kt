package io.github.ccch1mneyyy.dsh_app.runtime

import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.PosixFilePermissions
import java.security.MessageDigest
import java.util.UUID

internal object NativeProfileStore {
    class Failure(message: String) : Exception(message)

    data class Templates(
        val packageJson: ByteArray,
        val patchYaml: ByteArray,
        val pnpmWorkspace: ByteArray,
    )

    data class Result(
        val updated: List<String>,
        val warnings: List<String>,
        val backup: Boolean,
        val recovered: List<String>,
    )

    private const val STATE_DIR = ".geek-native-template"
    private const val TEMPLATE_DIR = "template"
    private const val BACKUP_DIR = "backup"
    private const val CORRUPT_DIR = "corrupt"
    private const val PACKAGE_FILE = "package.json"
    private const val PATCH_FILE = "cordis.patch.yml"
    private const val WORKSPACE_FILE = "pnpm-workspace.yaml"
    private const val LOCK_FILE = "package.json.lock"
    private const val ROOT_CONFIG = "# dsh profile root\n[]\n"

    private val idPattern = Regex("^([A-Za-z0-9_.-]+):(.*)$")

    fun install(
        profile: File,
        templates: Templates,
        pid: Long,
        lockWaitMs: Long = 5000L,
        now: () -> Long = { System.currentTimeMillis() },
    ): Result {
        if (!profile.isDirectory && !profile.mkdirs()) {
            throw Failure("Cannot create geek-native profile directory: ${profile.path}")
        }
        return withLock(profile, pid, lockWaitMs) {
            installLocked(profile, templates, now)
        }
    }

    private fun installLocked(profile: File, templates: Templates, now: () -> Long): Result {
        val templatePackageText = decodeUtf8(templates.packageJson)
            ?: throw Failure("Embedded geek-native package.json is not valid UTF-8")
        val templatePackage = parseJsonObject(templatePackageText)
            ?: throw Failure("Embedded geek-native package.json is not a JSON object")
        val templatePatchText = decodeUtf8(templates.patchYaml)
            ?: throw Failure("Embedded geek-native cordis.patch.yml is not valid UTF-8")
        validateYamlPatch(templatePatchText)?.let {
            throw Failure("Embedded geek-native cordis.patch.yml is invalid: $it")
        }
        if (decodeUtf8(templates.pnpmWorkspace) == null) {
            throw Failure("Embedded geek-native pnpm-workspace.yaml is not valid UTF-8")
        }

        val stateDir = File(profile, STATE_DIR)
        val templateDir = File(stateDir, TEMPLATE_DIR)
        val backupDir = File(stateDir, BACKUP_DIR)
        if (!templateDir.isDirectory && !templateDir.mkdirs()) {
            throw Failure("Cannot create geek-native profile template directory")
        }
        if (!backupDir.isDirectory && !backupDir.mkdirs()) {
            throw Failure("Cannot create geek-native profile backup directory")
        }

        val updated = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        val recovered = mutableListOf<String>()
        var backup = false

        val packageFile = File(profile, PACKAGE_FILE)
        val packageBaseFile = File(templateDir, PACKAGE_FILE)
        val packageBackupFile = File(backupDir, PACKAGE_FILE)
        var packageBytes = readIfExists(packageFile)
        val packageBaseBytes = readIfExists(packageBaseFile)?.takeIf { validPackageBytes(it) }
        val packageBase = packageBaseBytes?.let { parseJsonObject(decodeUtf8(it)!!) }
        var packageValue = packageBytes?.let { decodeUtf8(it)?.let(::parseJsonObject) }

        if (packageBytes != null && packageValue == null) {
            val restored = restoreBackup(packageFile, packageBytes, packageBackupFile, stateDir, now, warnings, recovered, ::validPackageBytes)
            if (restored == null) {
                throw Failure("geek-native profile package.json is unreadable; original preserved at ${packageFile.path}")
            }
            packageBytes = restored
            packageValue = parseJsonObject(decodeUtf8(restored)!!)
        }

        if (packageBytes == null) {
            replaceVerified(packageFile, templates.packageJson, null, packageBackupFile)
            updated += PACKAGE_FILE
        } else if (!bytesEqual(packageBytes, templates.packageJson)) {
            if (packageBase != null && bytesEqual(packageBytes, packageBaseBytes)) {
                backup = true
                replaceVerified(packageFile, templates.packageJson, packageBytes, packageBackupFile)
                updated += PACKAGE_FILE
            } else if (packageBase != null && !bytesEqual(templates.packageJson, packageBaseBytes)) {
                val merged = mergeJson(packageBase, packageValue!!, templatePackage, "", warnings)
                if (merged != packageValue) {
                    val mergedBytes = jsonText(merged).toByteArray(StandardCharsets.UTF_8)
                    if (!validPackageBytes(mergedBytes)) throw Failure("Merged geek-native package.json is invalid; original preserved")
                    backup = true
                    replaceVerified(packageFile, mergedBytes, packageBytes, packageBackupFile)
                    updated += PACKAGE_FILE
                }
            }
        }
        if (!bytesEqual(readIfExists(packageBaseFile), templates.packageJson)) {
            writeAtomic(packageBaseFile, templates.packageJson)
        }

        val patchFile = File(profile, PATCH_FILE)
        val patchBaseFile = File(templateDir, PATCH_FILE)
        val patchBackupFile = File(backupDir, PATCH_FILE)
        var patchBytes = readIfExists(patchFile)
        val patchBaseBytes = readIfExists(patchBaseFile)?.takeIf { validPatchBytes(it) }
        val patchBaseText = patchBaseBytes?.let { decodeUtf8(it) }
        var patchText = patchBytes?.let { decodeUtf8(it) }
        if (patchBytes != null && (patchText == null || validateYamlPatch(patchText!!) != null)) {
            val reason = patchText?.let { validateYamlPatch(it) } ?: "not valid UTF-8"
            val restored = restoreBackup(patchFile, patchBytes, patchBackupFile, stateDir, now, warnings, recovered, ::validPatchBytes)
            if (restored == null) {
                throw Failure("geek-native profile cordis.patch.yml is unreadable ($reason); original preserved at ${patchFile.path}")
            }
            patchBytes = restored
            patchText = decodeUtf8(restored)
        }

        if (patchBytes == null) {
            replaceVerified(patchFile, templates.patchYaml, null, patchBackupFile)
            updated += PATCH_FILE
        } else if (!bytesEqual(patchBytes, templates.patchYaml)) {
            if (patchBaseText != null && bytesEqual(patchBytes, patchBaseBytes)) {
                backup = true
                replaceVerified(patchFile, templates.patchYaml, patchBytes, patchBackupFile)
                updated += PATCH_FILE
            } else if (patchBaseText != null && !bytesEqual(templates.patchYaml, patchBaseBytes)) {
                val mergedText = mergeYamlPatch(patchBaseText, patchText!!, templatePatchText, warnings)
                if (mergedText != patchText) {
                    val mergedBytes = mergedText.toByteArray(StandardCharsets.UTF_8)
                    validateYamlPatch(mergedText)?.let { throw Failure("Merged geek-native cordis.patch.yml is invalid: $it") }
                    backup = true
                    replaceVerified(patchFile, mergedBytes, patchBytes, patchBackupFile)
                    updated += PATCH_FILE
                }
            }
        }
        if (!bytesEqual(readIfExists(patchBaseFile), templates.patchYaml)) {
            writeAtomic(patchBaseFile, templates.patchYaml)
        }

        val workspaceFile = File(profile, WORKSPACE_FILE)
        if (!workspaceFile.isFile) {
            writeAtomic(workspaceFile, templates.pnpmWorkspace)
            updated += WORKSPACE_FILE
        }

        val root = File(profile, "cordis.yml")
        if (!root.isFile) writeAtomic(root, ROOT_CONFIG.toByteArray(StandardCharsets.UTF_8))
        return Result(updated, warnings, backup, recovered)
    }

    private fun restoreBackup(
        target: File,
        corruptBytes: ByteArray,
        backupFile: File,
        stateDir: File,
        now: () -> Long,
        warnings: MutableList<String>,
        recovered: MutableList<String>,
        valid: (ByteArray) -> Boolean,
    ): ByteArray? {
        val backupBytes = readIfExists(backupFile) ?: return null
        if (!valid(backupBytes)) return null
        val corruptDir = File(stateDir, CORRUPT_DIR)
        if (!corruptDir.isDirectory && !corruptDir.mkdirs()) return null
        val corrupt = File(corruptDir, "${target.name}.${now()}.corrupt")
        writeAtomic(corrupt, corruptBytes)
        writeAtomic(target, backupBytes)
        warnings += "${target.name} was unreadable; restored backup (unreadable copy kept at ${corrupt.name})"
        recovered += target.name
        return backupBytes
    }

    private fun replaceVerified(target: File, bytes: ByteArray, previous: ByteArray?, backupFile: File) {
        if (previous != null) writeAtomic(backupFile, previous)
        try {
            writeAtomic(target, bytes)
            if (!bytesEqual(readIfExists(target), bytes)) throw IOException("written file did not verify")
        } catch (e: Exception) {
            if (previous != null) runCatching { writeAtomic(target, previous) }
            if (e is Failure) throw e
            throw Failure("Cannot update ${target.name}; original preserved (${e.javaClass.simpleName})")
        }
    }

    private fun writeAtomic(target: File, bytes: ByteArray) {
        val parent = target.parentFile ?: throw Failure("Invalid profile path: ${target.path}")
        if (!parent.isDirectory && !parent.mkdirs()) throw Failure("Cannot create directory: ${parent.path}")
        val temp = File(parent, ".${target.name}.${UUID.randomUUID()}.part")
        try {
            java.io.FileOutputStream(temp).use { output ->
                output.write(bytes)
                output.fd.sync()
            }
            try {
                Files.setPosixFilePermissions(temp.toPath(), PosixFilePermissions.fromString("rw-------"))
            } catch (_: Exception) {
            }
            try {
                Files.move(temp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            if (!target.isFile || !bytesEqual(readIfExists(target), bytes)) {
                throw IOException("atomic replacement did not produce the expected file")
            }
        } catch (e: Failure) {
            throw e
        } catch (e: Exception) {
            throw Failure("Cannot write ${target.name}: ${e.message ?: e.javaClass.simpleName}")
        } finally {
            runCatching { Files.deleteIfExists(temp.toPath()) }
        }
    }

    private fun withLock(profile: File, pid: Long, waitMs: Long, block: () -> Result): Result {
        val lock = File(profile, LOCK_FILE)
        val ownRecord = "$pid\n"
        val deadline = System.nanoTime() + waitMs.coerceAtLeast(0) * 1_000_000L
        var delay = 20L
        while (true) {
            try {
                createNew(lock, ownRecord)
                break
            } catch (_: FileAlreadyExistsException) {
                val record = readIfExists(lock)?.let { decodeUtf8(it) }
                if (record != null && shouldTakeOver(record, pid) && tryTakeOver(lock, record, pid)) continue
                if (System.nanoTime() >= deadline) {
                    throw Failure("geek-native profile is busy (${lock.name} is held); close the running engine and retry")
                }
                try {
                    Thread.sleep(delay)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    throw Failure("Interrupted while waiting for the geek-native profile lock")
                }
                delay = (delay * 2).coerceAtMost(200L)
            } catch (e: Failure) {
                throw e
            } catch (e: Exception) {
                throw Failure("Cannot lock geek-native profile: ${e.message ?: e.javaClass.simpleName}")
            }
        }
        try {
            return block()
        } finally {
            runCatching { Files.deleteIfExists(lock.toPath()) }
        }
    }

    private fun createNew(file: File, text: String) {
        var created = false
        try {
            Files.newOutputStream(file.toPath(), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE).use { output ->
                created = true
                output.write(text.toByteArray(StandardCharsets.UTF_8))
            }
            try {
                Files.setPosixFilePermissions(file.toPath(), PosixFilePermissions.fromString("rw-------"))
            } catch (_: Exception) {
            }
        } catch (e: Exception) {
            if (created) runCatching { Files.deleteIfExists(file.toPath()) }
            throw e
        }
    }

    private fun shouldTakeOver(record: String, ownPid: Long): Boolean {
        val holder = pidOf(record) ?: return false
        if (holder == ownPid) return false
        if (!File("/proc").isDirectory) return false
        return !File("/proc/$holder").exists()
    }

    private fun pidOf(record: String): Long? {
        if (!Regex("^[1-9][0-9]*\\n$").matches(record)) return null
        return record.trim().toLongOrNull()?.takeIf { it in 1..Int.MAX_VALUE.toLong() }
    }

    private fun tryTakeOver(lock: File, record: String, pid: Long): Boolean {
        val claim = File(lock.parentFile, "${lock.name}.takeover-${sha256Text(record).take(16)}")
        try {
            createNew(claim, "$pid\n")
        } catch (_: FileAlreadyExistsException) {
            return false
        } catch (_: Exception) {
            return false
        }
        try {
            val again = readIfExists(lock)?.let { decodeUtf8(it) } ?: return false
            if (again != record) return false
            val holder = pidOf(record) ?: return false
            if (holder == pid || !File("/proc").isDirectory || File("/proc/$holder").exists()) return false
            return Files.deleteIfExists(lock.toPath())
        } catch (_: Exception) {
            return false
        } finally {
            runCatching { Files.deleteIfExists(claim.toPath()) }
        }
    }

    private fun sha256Text(text: String): String = MessageDigest.getInstance("SHA-256")
        .digest(text.toByteArray(StandardCharsets.UTF_8))
        .joinToString("") { "%02x".format(it) }

    private fun readIfExists(file: File): ByteArray? = try {
        if (file.isFile) file.readBytes() else null
    } catch (_: Exception) {
        null
    }

    private fun bytesEqual(a: ByteArray?, b: ByteArray?): Boolean = a != null && b != null && a.contentEquals(b)

    private fun decodeUtf8(bytes: ByteArray): String? = try {
        StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes)).toString()
    } catch (_: Exception) {
        null
    }

    private fun validPackageBytes(bytes: ByteArray): Boolean {
        val text = decodeUtf8(bytes) ?: return false
        return parseJsonObject(text) != null
    }

    private fun validPatchBytes(bytes: ByteArray): Boolean {
        val text = decodeUtf8(bytes) ?: return false
        return validateYamlPatch(text) == null
    }

    private fun validateYamlPatch(text: String): String? {
        if (text.indexOf('\u0000') >= 0) return "contains NUL"
        val lines = text.replace("\r\n", "\n").replace('\r', '\n').split("\n")
        var sawContent = false
        for (raw in lines) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#") || line == "---" || line == "...") continue
            if (!sawContent) {
                if (line == "[]") return null
                if (!line.startsWith("-")) return "expected a YAML sequence"
                sawContent = true
            }
        }
        return null
    }

    private sealed interface JVal

    private data class JObj(val values: LinkedHashMap<String, JVal>) : JVal
    private data class JArr(val values: List<JVal>) : JVal
    private data class JStr(val value: String) : JVal
    private data class JNum(val raw: String) : JVal
    private data class JBool(val value: Boolean) : JVal
    private object JNull : JVal

    private class JsonFailure(message: String) : Exception(message)

    private class JsonParser(private val text: String) {
        private var index = 0

        fun parse(): JVal {
            skipSpace()
            val value = parseValue()
            skipSpace()
            if (index != text.length) fail("trailing data")
            return value
        }

        private fun parseValue(): JVal {
            if (index >= text.length) fail("unexpected end")
            return when (text[index]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> JStr(parseString())
                't' -> {
                    literal("true")
                    JBool(true)
                }
                'f' -> {
                    literal("false")
                    JBool(false)
                }
                'n' -> {
                    literal("null")
                    JNull
                }
                '-', in '0'..'9' -> parseNumber()
                else -> fail("unexpected character")
            }
        }

        private fun parseObject(): JObj {
            index++
            skipSpace()
            val map = LinkedHashMap<String, JVal>()
            if (peek() == '}') {
                index++
                return JObj(map)
            }
            while (true) {
                skipSpace()
                if (peek() != '"') fail("expected object key")
                val key = parseString()
                skipSpace()
                expect(':')
                index++
                skipSpace()
                map[key] = parseValue()
                skipSpace()
                when (peek()) {
                    ',' -> {
                        index++
                    }
                    '}' -> {
                        index++
                        return JObj(map)
                    }
                    else -> fail("expected ',' or '}'")
                }
            }
        }

        private fun parseArray(): JArr {
            index++
            skipSpace()
            val list = mutableListOf<JVal>()
            if (peek() == ']') {
                index++
                return JArr(list)
            }
            while (true) {
                skipSpace()
                list += parseValue()
                skipSpace()
                when (peek()) {
                    ',' -> {
                        index++
                    }
                    ']' -> {
                        index++
                        return JArr(list)
                    }
                    else -> fail("expected ',' or ']'")
                }
            }
        }

        private fun parseString(): String {
            expect('"')
            index++
            val builder = StringBuilder()
            while (index < text.length) {
                val c = text[index++]
                when (c) {
                    '"' -> return builder.toString()
                    '\\' -> {
                        if (index >= text.length) fail("unterminated escape")
                        when (val escape = text[index++]) {
                            '"' -> builder.append('"')
                            '\\' -> builder.append('\\')
                            '/' -> builder.append('/')
                            'b' -> builder.append('\b')
                            'f' -> builder.append('\u000C')
                            'n' -> builder.append('\n')
                            'r' -> builder.append('\r')
                            't' -> builder.append('\t')
                            'u' -> {
                                if (index + 4 > text.length) fail("short unicode escape")
                                val hex = text.substring(index, index + 4)
                                val code = hex.toIntOrNull(16) ?: fail("invalid unicode escape")
                                builder.append(code.toChar())
                                index += 4
                            }
                            else -> fail("invalid escape")
                        }
                    }
                    else -> {
                        if (c < ' ') fail("control character in string")
                        builder.append(c)
                    }
                }
            }
            fail("unterminated string")
        }

        private fun parseNumber(): JNum {
            val start = index
            if (text[index] == '-') index++
            if (index >= text.length) fail("invalid number")
            if (text[index] == '0') {
                index++
            } else if (text[index] in '1'..'9') {
                index++
                while (index < text.length && text[index].isDigit()) index++
            } else {
                fail("invalid number")
            }
            if (index < text.length && text[index] == '.') {
                index++
                if (index >= text.length || !text[index].isDigit()) fail("invalid fraction")
                while (index < text.length && text[index].isDigit()) index++
            }
            if (index < text.length && (text[index] == 'e' || text[index] == 'E')) {
                index++
                if (index < text.length && (text[index] == '+' || text[index] == '-')) index++
                if (index >= text.length || !text[index].isDigit()) fail("invalid exponent")
                while (index < text.length && text[index].isDigit()) index++
            }
            return JNum(text.substring(start, index))
        }

        private fun literal(expected: String) {
            if (!text.startsWith(expected, index)) fail("invalid literal")
            index += expected.length
        }

        private fun skipSpace() {
            while (index < text.length && text[index] in charArrayOf(' ', '\t', '\n', '\r')) index++
        }

        private fun peek(): Char {
            if (index >= text.length) fail("unexpected end")
            return text[index]
        }

        private fun expect(c: Char) {
            if (index >= text.length || text[index] != c) fail("expected '$c'")
        }

        private fun fail(message: String): Nothing = throw JsonFailure(message)
    }

    private fun parseJsonObject(text: String): JObj? = try {
        JsonParser(text).parse() as? JObj
    } catch (_: Exception) {
        null
    }

    private fun jsonText(value: JVal): String {
        val builder = StringBuilder()
        writeJson(value, 0, builder)
        builder.append('\n')
        return builder.toString()
    }

    private fun writeJson(value: JVal, indent: Int, out: StringBuilder) {
        when (value) {
            is JObj -> {
                if (value.values.isEmpty()) {
                    out.append("{}")
                    return
                }
                out.append("{\n")
                val entries = value.values.entries.toList()
                entries.forEachIndexed { index, entry ->
                    out.append("  ".repeat(indent + 1)).append(jsonString(entry.key)).append(": ")
                    writeJson(entry.value, indent + 1, out)
                    if (index != entries.lastIndex) out.append(',')
                    out.append('\n')
                }
                out.append("  ".repeat(indent)).append('}')
            }
            is JArr -> {
                if (value.values.isEmpty()) {
                    out.append("[]")
                    return
                }
                out.append("[\n")
                value.values.forEachIndexed { index, item ->
                    out.append("  ".repeat(indent + 1))
                    writeJson(item, indent + 1, out)
                    if (index != value.values.lastIndex) out.append(',')
                    out.append('\n')
                }
                out.append("  ".repeat(indent)).append(']')
            }
            is JStr -> out.append(jsonString(value.value))
            is JNum -> out.append(value.raw)
            is JBool -> out.append(if (value.value) "true" else "false")
            JNull -> out.append("null")
        }
    }

    private fun jsonString(value: String): String {
        val out = StringBuilder("\"")
        for (c in value) {
            when (c) {
                '"' -> out.append("\\\"")
                '\\' -> out.append("\\\\")
                '\b' -> out.append("\\b")
                '\u000C' -> out.append("\\f")
                '\n' -> out.append("\\n")
                '\r' -> out.append("\\r")
                '\t' -> out.append("\\t")
                else -> if (c < ' ') out.append("\\u%04x".format(c.code)) else out.append(c)
            }
        }
        out.append('"')
        return out.toString()
    }

    private fun mergeJson(base: JVal, ours: JVal, theirs: JVal, path: String, warnings: MutableList<String>): JVal {
        if (ours == theirs) return ours
        if (ours == base) return theirs
        if (theirs == base) return ours
        if (base is JObj && ours is JObj && theirs is JObj) {
            val merged = LinkedHashMap<String, JVal>()
            for ((key, value) in ours.values) {
                val childPath = if (path.isEmpty()) key else "$path.$key"
                val baseValue = base.values[key]
                val templateValue = theirs.values[key]
                when {
                    templateValue == null -> {
                        if (baseValue == null) {
                            merged[key] = value
                        } else if (value == baseValue) {
                        } else {
                            merged[key] = value
                            warnings += "$childPath: kept user value although the template removed it"
                        }
                    }
                    baseValue == null -> {
                        merged[key] = value
                        if (value != templateValue) warnings += "$childPath: kept existing value instead of the template value"
                    }
                    else -> merged[key] = mergeJson(baseValue, value, templateValue, childPath, warnings)
                }
            }
            for ((key, templateValue) in theirs.values) {
                if (ours.values.containsKey(key)) continue
                val baseValue = base.values[key]
                if (baseValue == null) {
                    merged[key] = templateValue
                } else if (baseValue != templateValue) {
                    val childPath = if (path.isEmpty()) key else "$path.$key"
                    warnings += "$childPath: user removed it; template change not applied"
                }
            }
            return JObj(merged)
        }
        if (base is JArr && ours is JArr && theirs is JArr) {
            val baseStrings = base.values.map { (it as? JStr)?.value ?: return conflict(path, warnings, ours) }
            val ourStrings = ours.values.map { (it as? JStr)?.value ?: return conflict(path, warnings, ours) }
            val templateStrings = theirs.values.map { (it as? JStr)?.value ?: return conflict(path, warnings, ours) }
            val merged = mergeStringArray(baseStrings, ourStrings, templateStrings, path, warnings)
            return JArr(merged.map(::JStr))
        }
        return conflict(path, warnings, ours)
    }

    private fun conflict(path: String, warnings: MutableList<String>, ours: JVal): JVal {
        warnings += "${path.ifEmpty { "package.json" }}: kept user value conflict with template update"
        return ours
    }

    private fun mergeStringArray(
        base: List<String>,
        ours: List<String>,
        theirs: List<String>,
        path: String,
        warnings: MutableList<String>,
    ): List<String> {
        val baseSet = base.toSet()
        val theirsSet = theirs.toSet()
        val added = theirs.filter { it !in baseSet }
        val removed = base.filter { it !in theirsSet }
        val merged = ours.toMutableList()
        for (item in removed) {
            if (item in merged) warnings += "$path: kept $item although the template removed it"
        }
        for (item in added) {
            if (item in merged) continue
            val templateIndex = theirs.indexOf(item)
            var insertAt = -1
            for (i in templateIndex - 1 downTo 0) {
                val at = merged.indexOf(theirs[i])
                if (at >= 0) {
                    insertAt = at + 1
                    break
                }
            }
            if (insertAt < 0) {
                for (i in templateIndex + 1 until theirs.size) {
                    val at = merged.indexOf(theirs[i])
                    if (at >= 0) {
                        insertAt = at
                        break
                    }
                }
            }
            if (insertAt < 0) insertAt = merged.size
            merged.add(insertAt, item)
        }
        return merged
    }

    private data class YamlBlock(val key: String?, val lines: List<String>)

    private data class YamlSeq(val prelude: List<String>, val items: List<YamlBlock>, val trailingNewline: Boolean)

    private fun parseYamlSeq(text: String, nested: Boolean): YamlSeq? {
        val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
        val trailingNewline = normalized.endsWith("\n")
        val body = if (trailingNewline) normalized.dropLast(1) else normalized
        val lines = if (normalized.isEmpty()) emptyList() else body.split("\n")
        val marker = if (nested) "    -" else "-"
        fun startsItem(line: String): Boolean =
            line == marker || line.startsWith("$marker ")
        val first = lines.indexOfFirst(::startsItem)
        if (first < 0) return YamlSeq(lines, emptyList(), trailingNewline)
        val prelude = lines.subList(0, first).toList()
        val items = mutableListOf<YamlBlock>()
        var start = first
        while (start < lines.size) {
            var end = start + 1
            while (end < lines.size && !startsItem(lines[end])) end++
            val blockLines = lines.subList(start, end).toList()
            items += YamlBlock(blockKey(blockLines, nested), blockLines)
            start = end
        }
        return YamlSeq(prelude, items, trailingNewline)
    }

    private fun blockKey(lines: List<String>, nested: Boolean): String? {
        if (lines.isEmpty()) return null
        val marker = if (nested) "    -" else "-"
        val firstRest = lines[0].removePrefix(marker).trimStart()
        if (firstRest.isNotEmpty()) {
            val match = idPattern.find(firstRest) ?: return null
            val key = match.groupValues[1]
            val value = yamlScalar(match.groupValues[2])
            if (key == "id") return value
            return key
        }
        val mapIndent = if (nested) 6 else 2
        for (line in lines.drop(1)) {
            if (line.trimStart().startsWith("#")) continue
            val indent = line.length - line.trimStart().length
            if (indent != mapIndent) continue
            val match = idPattern.find(line.trimStart()) ?: continue
            val key = match.groupValues[1]
            if (key != "id") continue
            return yamlScalar(match.groupValues[2])
        }
        return null
    }

    private fun yamlScalar(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.length >= 2 && ((trimmed.first() == '\'' && trimmed.last() == '\'') ||
                (trimmed.first() == '"' && trimmed.last() == '"'))) {
            return trimmed.substring(1, trimmed.length - 1)
        }
        return trimmed.substringBefore(" #").trim().ifEmpty { null }
    }

    private fun mergeYamlPatch(baseText: String, oursText: String, templateText: String, warnings: MutableList<String>): String {
        val base = parseYamlSeq(baseText, false) ?: run {
            warnings += "cordis.patch.yml: template baseline could not be parsed; kept user file"
            return oursText
        }
        val ours = parseYamlSeq(oursText, false) ?: run {
            warnings += "cordis.patch.yml: user file could not be parsed; kept user file"
            return oursText
        }
        val theirs = parseYamlSeq(templateText, false) ?: run {
            warnings += "cordis.patch.yml: embedded template could not be parsed; kept user file"
            return oursText
        }
        if (ours.items.isEmpty() && base.items.isNotEmpty() &&
            oursText.replace("\r\n", "\n").replace('\r', '\n') != baseText.replace("\r\n", "\n").replace('\r', '\n')) {
            warnings += "cordis.patch.yml: kept user-cleared patch"
            return oursText
        }
        val prelude = when {
            ours.prelude == base.prelude -> theirs.prelude
            theirs.prelude == base.prelude -> ours.prelude
            ours.prelude == theirs.prelude -> ours.prelude
            else -> {
                warnings += "cordis.patch.yml: kept user header conflict with template update"
                ours.prelude
            }
        }
        val mergedItems = mergeYamlItems(base.items, ours.items, theirs.items, false, "cordis.patch.yml", warnings)
        val merged = YamlSeq(prelude, mergedItems, ours.trailingNewline)
        val rendered = renderYaml(merged)
        return if (rendered == oursText.replace("\r\n", "\n").replace('\r', '\n')) oursText else rendered
    }

    private fun mergeYamlItems(
        base: List<YamlBlock>,
        ours: List<YamlBlock>,
        theirs: List<YamlBlock>,
        nested: Boolean,
        path: String,
        warnings: MutableList<String>,
    ): List<YamlBlock> {
        val baseKeys = base.map { it.key }
        val ourKeys = ours.map { it.key }
        val templateKeys = theirs.map { it.key }
        fun unique(keys: List<String?>): Map<String, Int> {
            val result = LinkedHashMap<String, Int>()
            for ((index, key) in keys.withIndex()) {
                if (key != null && keys.count { it == key } == 1) result[key] = index
            }
            return result
        }
        val bIndex = unique(baseKeys)
        val oIndex = unique(ourKeys)
        val tIndex = unique(templateKeys)
        val duplicates = (baseKeys + ourKeys + templateKeys).filterNotNull().toSet().filter { key ->
            listOf(baseKeys, ourKeys, templateKeys).any { keys -> keys.count { it == key } > 1 }
        }.toSet()
        val merged = mutableListOf<YamlBlock>()
        for (block in ours) {
            val key = block.key
            if (key == null) {
                merged += block
                continue
            }
            if (key in duplicates) {
                merged += block
                continue
            }
            val b = bIndex[key]
            val t = tIndex[key]
            val bBlock = b?.let { base[it] }
            val tBlock = t?.let { theirs[it] }
            if (bBlock == null) {
                if (tBlock != null && linesText(tBlock.lines) != linesText(block.lines)) {
                    warnings += "$path: kept existing entry '$key' instead of duplicate template entry"
                }
                merged += block
                continue
            }
            if (tBlock == null) {
                if (linesText(block.lines) == linesText(bBlock.lines)) {
                    continue
                }
                warnings += "$path: kept user-modified entry '$key' although the template removed it"
                merged += block
                continue
            }
            if (linesText(tBlock.lines) == linesText(bBlock.lines)) {
                merged += block
                continue
            }
            if (linesText(block.lines) == linesText(bBlock.lines)) {
                merged += tBlock
                continue
            }
            if (linesText(block.lines) == linesText(tBlock.lines)) {
                merged += block
                continue
            }
            if (!nested && key == "insert") {
                val nestedMerged = mergeYamlInsert(bBlock.lines, block.lines, tBlock.lines, path, warnings)
                if (nestedMerged != null && linesText(nestedMerged) != linesText(block.lines)) {
                    merged += YamlBlock(key, nestedMerged)
                } else {
                    merged += block
                }
            } else {
                warnings += "$path: kept user-modified entry '$key' instead of applying template update"
                merged += block
            }
        }
        for ((t, block) in theirs.withIndex()) {
            val key = block.key ?: continue
            if (key in duplicates) continue
            if (oIndex.containsKey(key)) continue
            val b = bIndex[key]
            if (b != null) {
                if (linesText(block.lines) != linesText(base[b].lines)) {
                    warnings += "$path: user removed entry '$key'; template change not applied"
                }
                continue
            }
            val insertAt = insertionPoint(theirs, t, merged)
            merged.add(insertAt, block)
        }
        return merged
    }

    private fun mergeYamlInsert(
        baseLines: List<String>,
        ourLines: List<String>,
        templateLines: List<String>,
        path: String,
        warnings: MutableList<String>,
    ): List<String>? {
        val base = parseYamlSeq(linesText(baseLines), true) ?: return null
        val ours = parseYamlSeq(linesText(ourLines), true) ?: return null
        val theirs = parseYamlSeq(linesText(templateLines), true) ?: return null
        if (ours.items.isEmpty() && base.items.isNotEmpty() && linesText(ourLines) != linesText(baseLines)) {
            warnings += "$path.insert: kept user-modified insertion list"
            return null
        }
        val merged = mergeYamlItems(base.items, ours.items, theirs.items, true, "$path.insert", warnings)
        return renderYamlSeqLines(YamlSeq(ours.prelude, merged, false)).split("\n")
    }

    private fun insertionPoint(template: List<YamlBlock>, templateIndex: Int, current: MutableList<YamlBlock>): Int {
        for (i in templateIndex - 1 downTo 0) {
            val key = template[i].key ?: continue
            val at = current.indexOfLast { it.key == key }
            if (at >= 0) return at + 1
        }
        for (i in templateIndex + 1 until template.size) {
            val key = template[i].key ?: continue
            val at = current.indexOfFirst { it.key == key }
            if (at >= 0) return at
        }
        return current.size
    }

    private fun linesText(lines: List<String>): String = lines.joinToString("\n")

    private fun renderYaml(seq: YamlSeq): String = renderYamlSeqLines(seq) + if (seq.trailingNewline) "\n" else ""

    private fun renderYamlSeqLines(seq: YamlSeq): String {
        val lines = mutableListOf<String>()
        lines += seq.prelude
        seq.items.forEach { lines += it.lines }
        return lines.joinToString("\n")
    }
}
