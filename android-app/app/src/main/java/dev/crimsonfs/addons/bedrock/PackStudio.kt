package dev.crimsonfs.addons.bedrock

import dev.crimsonfs.addons.zip4j.Zip4jManager
import dev.crimsonfs.addons.zip4j.Zip4jResult
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

enum class IssueSeverity { ERROR, WARNING }

data class ManifestIssue(
    val severity: IssueSeverity,
    val field: String,
    val message: String,
)

data class ManifestReport(
    val packName: String?,
    val formatVersion: Int?,
    val headerUuid: String?,
    val headerVersion: String?,
    val moduleCount: Int,
    val dependencyCount: Int,
    val issues: List<ManifestIssue>,
) {
    val isValid: Boolean get() = issues.none { it.severity == IssueSeverity.ERROR }
}

/**
 * Pure-JVM Minecraft Bedrock `manifest.json` validator, UUIDv4 regenerator, and version bumper.
 * Uses a minimal self-contained JSON parser so unit tests run on plain JUnit without Android stubs.
 */
object BedrockManifestValidator {
    private val UUID_REGEX = Regex(
        "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$",
    )

    fun isValidUuid(value: String?): Boolean = value != null && UUID_REGEX.matches(value)

    fun validate(
        manifestJson: String,
        availablePaths: Set<String>? = null,
    ): ManifestReport {
        val issues = mutableListOf<ManifestIssue>()
        val root: Map<String, Any?> = try {
            val parsed = MiniJson.parse(manifestJson)
            if (parsed is Map<*, *>) {
                @Suppress("UNCHECKED_CAST")
                parsed as Map<String, Any?>
            } else {
                issues += ManifestIssue(IssueSeverity.ERROR, "root", "manifest.json root must be a JSON object.")
                return ManifestReport(null, null, null, null, 0, 0, issues)
            }
        } catch (e: MiniJsonException) {
            issues += ManifestIssue(IssueSeverity.ERROR, "line ${e.line}", e.message ?: "Invalid JSON syntax.")
            return ManifestReport(null, null, null, null, 0, 0, issues)
        }

        val fmtNum = (root["format_version"] as? Number)?.toInt()
        if (fmtNum == null || fmtNum < 1) {
            issues += ManifestIssue(IssueSeverity.ERROR, "format_version", "Missing or invalid integer format_version (expected 1 or 2).")
        }

        @Suppress("UNCHECKED_CAST")
        val header = root["header"] as? Map<String, Any?>
        val seenUuids = mutableMapOf<String, String>()
        var packName: String? = null
        var headerUuid: String? = null
        var headerVer: String? = null

        if (header == null) {
            issues += ManifestIssue(IssueSeverity.ERROR, "header", "Missing required 'header' object.")
        } else {
            packName = header["name"] as? String
            if (packName.isNullOrBlank()) {
                issues += ManifestIssue(IssueSeverity.WARNING, "header.name", "Pack name is missing or empty.")
            }
            headerUuid = header["uuid"] as? String
            if (!isValidUuid(headerUuid)) {
                issues += ManifestIssue(IssueSeverity.ERROR, "header.uuid", "Invalid or missing UUIDv4: '${headerUuid ?: ""}'.")
            } else {
                seenUuids[headerUuid!!.lowercase()] = "header.uuid"
            }
            headerVer = validateVersionTuple(header["version"], "header.version", issues)
        }

        @Suppress("UNCHECKED_CAST")
        val modules = root["modules"] as? List<Any?>
        var moduleCount = 0
        if (modules.isNullOrEmpty()) {
            issues += ManifestIssue(IssueSeverity.ERROR, "modules", "At least one module is required in 'modules'.")
        } else {
            moduleCount = modules.size
            modules.forEachIndexed { idx, rawMod ->
                @Suppress("UNCHECKED_CAST")
                val mod = rawMod as? Map<String, Any?>
                if (mod == null) {
                    issues += ManifestIssue(IssueSeverity.ERROR, "modules[$idx]", "Module entry must be a JSON object.")
                    return@forEachIndexed
                }
                val type = mod["type"] as? String
                if (type.isNullOrBlank()) {
                    issues += ManifestIssue(IssueSeverity.ERROR, "modules[$idx].type", "Missing module type (e.g. resources, data, script).")
                }
                val modUuid = mod["uuid"] as? String
                if (!isValidUuid(modUuid)) {
                    issues += ManifestIssue(IssueSeverity.ERROR, "modules[$idx].uuid", "Invalid or missing module UUID.")
                } else {
                    val lower = modUuid!!.lowercase()
                    val prev = seenUuids[lower]
                    if (prev != null) {
                        issues += ManifestIssue(IssueSeverity.ERROR, "modules[$idx].uuid", "Duplicate UUID matches $prev ($modUuid).")
                    } else {
                        seenUuids[lower] = "modules[$idx].uuid"
                    }
                }
                validateVersionTuple(mod["version"], "modules[$idx].version", issues)
                if (type == "script") {
                    val entry = mod["entry"] as? String
                    if (entry.isNullOrBlank()) {
                        issues += ManifestIssue(IssueSeverity.ERROR, "modules[$idx].entry", "Script module missing 'entry' path.")
                    } else if (availablePaths != null && entry.replace('\\', '/').trimStart('/') !in availablePaths) {
                        issues += ManifestIssue(IssueSeverity.ERROR, "modules[$idx].entry", "Referenced script file missing: $entry")
                    }
                }
                if (type == "resources" && availablePaths != null) {
                    val hasTextures = availablePaths.any { it.startsWith("textures/") }
                    if (!hasTextures) {
                        issues += ManifestIssue(IssueSeverity.WARNING, "textures/", "Resource pack contains no files under textures/.")
                    }
                }
            }
        }

        @Suppress("UNCHECKED_CAST")
        val deps = root["dependencies"] as? List<Any?>
        var depCount = 0
        if (deps != null) {
            depCount = deps.size
            deps.forEachIndexed { idx, rawDep ->
                @Suppress("UNCHECKED_CAST")
                val dep = rawDep as? Map<String, Any?> ?: return@forEachIndexed
                val depUuid = dep["uuid"] as? String
                val modName = dep["module_name"] as? String
                if (depUuid == null && modName == null) {
                    issues += ManifestIssue(IssueSeverity.ERROR, "dependencies[$idx]", "Dependency needs either 'uuid' or 'module_name'.")
                } else if (depUuid != null && !isValidUuid(depUuid)) {
                    issues += ManifestIssue(IssueSeverity.ERROR, "dependencies[$idx].uuid", "Invalid dependency UUID: $depUuid")
                } else if (depUuid != null && depUuid.lowercase() in seenUuids) {
                    issues += ManifestIssue(IssueSeverity.WARNING, "dependencies[$idx].uuid", "Pack references its own UUID (${seenUuids[depUuid.lowercase()]}).")
                }
                val depVer = validateVersionTuple(dep["version"], "dependencies[$idx].version", issues)
                if (depUuid != null && headerUuid != null && depUuid.equals(headerUuid, ignoreCase = true) && depVer != null && headerVer != null && depVer != headerVer) {
                    issues += ManifestIssue(IssueSeverity.WARNING, "dependencies[$idx].version", "Dependency version $depVer does not match header.version $headerVer.")
                }
            }
        }

        return ManifestReport(packName, fmtNum, headerUuid, headerVer, moduleCount, depCount, issues)
    }

    /**
     * Regenerate fresh UUIDv4s for `header.uuid` and every module UUID, updating any matching
     * internal `dependencies` references (plus optional patch version bump).
     * Returns `(updatedJson, uuidMapping)`.
     */
    fun regenerateUuidsAndBump(
        manifestJson: String,
        bumpPatch: Boolean = false,
        externalUuidMap: Map<String, String> = emptyMap(),
    ): Pair<String, Map<String, String>> {
        val parsed = MiniJson.parse(manifestJson)
        @Suppress("UNCHECKED_CAST")
        val root = (parsed as Map<String, Any?>).toMutableMap()
        val mapping = externalUuidMap.toMutableMap()

        @Suppress("UNCHECKED_CAST")
        val header = (root["header"] as? Map<String, Any?>)?.toMutableMap()
        if (header != null) {
            val oldUuid = (header["uuid"] as? String)?.lowercase()
            val fresh = UUID.randomUUID().toString()
            if (oldUuid != null) mapping[oldUuid] = fresh
            header["uuid"] = fresh
            if (bumpPatch) {
                header["version"] = bumpVersionList(header["version"])
            }
            root["header"] = header
        }

        @Suppress("UNCHECKED_CAST")
        val modules = (root["modules"] as? List<Any?>)?.map { rawMod ->
            @Suppress("UNCHECKED_CAST")
            val mod = (rawMod as? Map<String, Any?>)?.toMutableMap() ?: return@map rawMod
            val oldUuid = (mod["uuid"] as? String)?.lowercase()
            val fresh = UUID.randomUUID().toString()
            if (oldUuid != null) mapping[oldUuid] = fresh
            mod["uuid"] = fresh
            if (bumpPatch) {
                mod["version"] = bumpVersionList(mod["version"])
            }
            mod
        }
        if (modules != null) root["modules"] = modules

        @Suppress("UNCHECKED_CAST")
        val deps = (root["dependencies"] as? List<Any?>)?.map { rawDep ->
            @Suppress("UNCHECKED_CAST")
            val dep = (rawDep as? Map<String, Any?>)?.toMutableMap() ?: return@map rawDep
            val oldUuid = (dep["uuid"] as? String)?.lowercase()
            if (oldUuid != null && oldUuid in mapping) {
                dep["uuid"] = mapping[oldUuid]
                if (bumpPatch) {
                    dep["version"] = bumpVersionList(dep["version"])
                }
            }
            dep
        }
        if (deps != null) root["dependencies"] = deps

        return MiniJson.stringify(root, indent = 0) to mapping
    }

    private fun validateVersionTuple(raw: Any?, field: String, issues: MutableList<ManifestIssue>): String? {
        if (raw == null) {
            issues += ManifestIssue(IssueSeverity.ERROR, field, "Missing version array (e.g. [1, 0, 0]).")
            return null
        }
        if (raw is String) return raw
        val list = raw as? List<*>
        if (list == null || list.size != 3 || list.any { it !is Number }) {
            issues += ManifestIssue(IssueSeverity.ERROR, field, "Version must be a 3-integer array [major, minor, patch].")
            return null
        }
        return list.joinToString(prefix = "[", postfix = "]", separator = ".") { (it as Number).toInt().toString() }
    }

    private fun bumpVersionList(raw: Any?): Any? {
        val list = raw as? List<*> ?: return raw
        if (list.size == 3 && list.all { it is Number }) {
            val a = (list[0] as Number).toInt()
            val b = (list[1] as Number).toInt()
            val c = (list[2] as Number).toInt() + 1
            return listOf(a, b, c)
        }
        return raw
    }
}

/**
 * File-level helpers for Pack Studio: works on both extracted pack folders and `.mcpack`/`.mcaddon` archives.
 */
object PackStudioFiles {
    fun loadManifest(target: File): Result<Pair<String, Set<String>?>> = runCatching {
        if (target.isDirectory) {
            val mf = File(target, "manifest.json")
            require(mf.isFile) { "No manifest.json found in folder '${target.name}'." }
            val paths = target.walkTopDown()
                .filter { it.isFile }
                .map { it.relativeTo(target).path.replace('\\', '/') }
                .toSet()
            mf.readText() to paths
        } else {
            val z = net.lingala.zip4j.ZipFile(target)
            val entryNames = z.fileHeaders.map { it.fileName.replace('\\', '/').trimStart('/') }.toSet()
            val mfPath = entryNames.firstOrNull { it == "manifest.json" || it.endsWith("/manifest.json") }
                ?: error("No manifest.json found inside '${target.name}'.")
            val res = Zip4jManager.readEntryBytes(target, mfPath)
            val bytes = when (res) {
                is Zip4jResult.Ok -> res.value
                is Zip4jResult.Error -> error(res.message)
            }
            bytes.decodeToString() to entryNames
        }
    }

    fun saveManifestAndRepack(target: File, updatedJson: String): Result<String> = runCatching {
        if (target.isDirectory) {
            val mf = File(target, "manifest.json")
            val tmp = File(target, "manifest.json.crimson.tmp")
            FileOutputStream(tmp).use {
                it.write(updatedJson.encodeToByteArray())
                it.fd.sync()
            }
            if (mf.exists()) mf.delete()
            check(tmp.renameTo(mf)) { "Could not replace manifest.json." }
            "Updated ${mf.name}"
        } else {
            val z = net.lingala.zip4j.ZipFile(target)
            val mfPath = z.fileHeaders
                .map { it.fileName.replace('\\', '/').trimStart('/') }
                .firstOrNull { it == "manifest.json" || it.endsWith("/manifest.json") }
                ?: "manifest.json"
            when (val res = Zip4jManager.replaceEntryBytesInPlace(target, mfPath, updatedJson.encodeToByteArray())) {
                is Zip4jResult.Ok -> "Updated $mfPath inside ${target.name}"
                is Zip4jResult.Error -> error(res.message)
            }
        }
    }
}

class MiniJsonException(message: String, val line: Int) : RuntimeException(message)

/**
 * Minimal pure-Kotlin JSON parser & pretty-printer (supports objects, arrays, strings, numbers,
 * booleans, null; tracks line numbers for manifest diagnostics).
 */
internal object MiniJson {
    fun parse(input: String): Any? {
        val p = Parser(input)
        val v = p.parseValue()
        p.skipWs()
        if (!p.eof()) p.fail("Unexpected trailing character '${p.peek()}'")
        return v
    }

    fun stringify(value: Any?, indent: Int): String = buildString {
        writeValue(value, indent, this)
    }

    private fun writeValue(v: Any?, indent: Int, sb: StringBuilder) {
        val pad = "  ".repeat(indent)
        val inner = "  ".repeat(indent + 1)
        when (v) {
            null -> sb.append("null")
            is Boolean -> sb.append(v.toString())
            is Number -> {
                val d = v.toDouble()
                if (d % 1.0 == 0.0 && d in Long.MIN_VALUE.toDouble()..Long.MAX_VALUE.toDouble()) {
                    sb.append(v.toLong())
                } else {
                    sb.append(v.toString())
                }
            }
            is String -> appendQuoted(v, sb)
            is List<*> -> {
                if (v.isEmpty()) {
                    sb.append("[]")
                } else if (v.all { it is Number || it is Boolean }) {
                    sb.append("[")
                    v.forEachIndexed { i, e ->
                        if (i > 0) sb.append(", ")
                        writeValue(e, 0, sb)
                    }
                    sb.append("]")
                } else {
                    sb.append("[\n")
                    v.forEachIndexed { i, e ->
                        sb.append(inner)
                        writeValue(e, indent + 1, sb)
                        if (i < v.lastIndex) sb.append(",")
                        sb.append("\n")
                    }
                    sb.append(pad).append("]")
                }
            }
            is Map<*, *> -> {
                if (v.isEmpty()) {
                    sb.append("{}")
                } else {
                    sb.append("{\n")
                    val entries = v.entries.toList()
                    entries.forEachIndexed { i, (k, e) ->
                        sb.append(inner)
                        appendQuoted(k.toString(), sb)
                        sb.append(": ")
                        writeValue(e, indent + 1, sb)
                        if (i < entries.lastIndex) sb.append(",")
                        sb.append("\n")
                    }
                    sb.append(pad).append("}")
                }
            }
            else -> appendQuoted(v.toString(), sb)
        }
    }

    private fun appendQuoted(s: String, sb: StringBuilder) {
        sb.append('"')
        for (c in s) {
            when (c) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> sb.append(c)
            }
        }
        sb.append('"')
    }

    private class Parser(private val s: String) {
        private var i = 0
        private var line = 1

        fun eof(): Boolean = i >= s.length
        fun peek(): Char = s[i]
        fun fail(msg: String): Nothing = throw MiniJsonException(msg, line)

        fun skipWs() {
            while (!eof()) {
                val c = s[i]
                if (c == '\n') { line++; i++ }
                else if (c == ' ' || c == '\t' || c == '\r') { i++ }
                else break
            }
        }

        fun parseValue(): Any? {
            skipWs()
            if (eof()) fail("Unexpected end of JSON input")
            return when (peek()) {
                '{' -> parseObj()
                '[' -> parseArr()
                '"' -> parseStr()
                't' -> expect("true", true)
                'f' -> expect("false", false)
                'n' -> expect("null", null)
                '-', in '0'..'9' -> parseNum()
                else -> fail("Unexpected token '${peek()}'")
            }
        }

        private fun expect(lit: String, value: Any?): Any? {
            if (!s.startsWith(lit, i)) fail("Expected '$lit'")
            i += lit.length
            return value
        }

        private fun parseObj(): Map<String, Any?> {
            i++ // '{'
            val map = linkedMapOf<String, Any?>()
            skipWs()
            if (!eof() && peek() == '}') { i++; return map }
            while (true) {
                skipWs()
                if (eof() || peek() != '"') fail("Expected quoted object key")
                val k = parseStr()
                skipWs()
                if (eof() || peek() != ':') fail("Expected ':' after key '$k'")
                i++
                map[k] = parseValue()
                skipWs()
                if (eof()) fail("Unterminated object")
                when (peek()) {
                    ',' -> i++
                    '}' -> { i++; return map }
                    else -> fail("Expected ',' or '}' in object")
                }
            }
        }

        private fun parseArr(): List<Any?> {
            i++ // '['
            val list = mutableListOf<Any?>()
            skipWs()
            if (!eof() && peek() == ']') { i++; return list }
            while (true) {
                list += parseValue()
                skipWs()
                if (eof()) fail("Unterminated array")
                when (peek()) {
                    ',' -> i++
                    ']' -> { i++; return list }
                    else -> fail("Expected ',' or ']' in array")
                }
            }
        }

        private fun parseStr(): String {
            i++ // '"'
            val sb = StringBuilder()
            while (!eof()) {
                val c = s[i++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (eof()) fail("Unterminated escape sequence")
                        when (val esc = s[i++]) {
                            '"', '\\', '/' -> sb.append(esc)
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'u' -> {
                                if (i + 4 > s.length) fail("Invalid unicode escape")
                                sb.append(s.substring(i, i + 4).toInt(16).toChar())
                                i += 4
                            }
                            else -> fail("Unknown escape '\\$esc'")
                        }
                    }
                    '\n' -> fail("Unescaped newline inside string")
                    else -> sb.append(c)
                }
            }
            fail("Unterminated string literal")
        }

        private fun parseNum(): Number {
            val start = i
            if (peek() == '-') i++
            while (!eof() && s[i] in '0'..'9') i++
            var isFloat = false
            if (!eof() && s[i] == '.') {
                isFloat = true
                i++
                while (!eof() && s[i] in '0'..'9') i++
            }
            if (!eof() && (s[i] == 'e' || s[i] == 'E')) {
                isFloat = true
                i++
                if (!eof() && (s[i] == '+' || s[i] == '-')) i++
                while (!eof() && s[i] in '0'..'9') i++
            }
            val token = s.substring(start, i)
            return if (isFloat) token.toDoubleOrNull() ?: fail("Invalid number '$token'")
            else token.toLongOrNull() ?: fail("Invalid integer '$token'")
        }
    }
}
