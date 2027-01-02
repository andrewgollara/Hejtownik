package pl.hejtownik.core.watch

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlin.time.Instant
import kotlinx.serialization.json.put

enum class WatchImportError { TooLarge, NotJson, WrongFormat, UnsupportedVersion, TooManyEntries }

sealed interface WatchImport {
    class Accepted(val entries: List<WatchEntry>, val skipped: Int) : WatchImport

    class Rejected(val reason: WatchImportError) : WatchImport
}

object WatchCodec {

    const val FORMAT = "hejtownik-watch"
    const val VERSION = 1
    internal const val MAX_DEPTH = 16

    private val json = Json

    fun encode(entries: List<WatchEntry>): String = buildJsonObject {
        put("format", FORMAT)
        put("version", VERSION)
        put("entries", buildJsonArray { for (e in entries) add(encodeEntry(e, withSnooze = false)) })
    }.toString()

    internal fun encodeEntry(e: WatchEntry, withSnooze: Boolean): JsonObject = buildJsonObject {
        put("id", e.id)
        put("text", e.text)
        put("kind", e.kind.name.lowercase())
        put("match", e.match.name.lowercase())
        put("severity", e.severity.name.lowercase())
        put("intent", e.intent.name.lowercase())
        put("scope", e.scope.name.lowercase())
        put("obfuscation", e.obfuscation.name.lowercase())
        if (e.exceptions.isNotEmpty()) put("exceptions", buildJsonArray { e.exceptions.forEach { add(JsonPrimitive(it)) } })
        e.note?.let { put("note", it) }
        put("enabled", e.enabled)
        if (withSnooze) e.snoozeUntil?.let { put("snoozeUntil", it.toEpochMilliseconds()) }
    }

    fun decode(text: String): WatchImport {
        if (text.length > WatchLimits.MAX_IMPORT_BYTES || text.encodeToByteArray().size > WatchLimits.MAX_IMPORT_BYTES) {
            return WatchImport.Rejected(WatchImportError.TooLarge)
        }
        if (nestingDepth(text) > MAX_DEPTH) return WatchImport.Rejected(WatchImportError.NotJson)
        val root = try {
            json.parseToJsonElement(text)
        } catch (e: IllegalArgumentException) {
            return WatchImport.Rejected(WatchImportError.NotJson)
        }
        if (root !is JsonObject) return WatchImport.Rejected(WatchImportError.WrongFormat)
        if (root.string("format") != FORMAT) return WatchImport.Rejected(WatchImportError.WrongFormat)
        val version = (root["version"] as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull
            ?: return WatchImport.Rejected(WatchImportError.WrongFormat)
        if (version != VERSION) return WatchImport.Rejected(WatchImportError.UnsupportedVersion)
        val array = root["entries"] as? JsonArray ?: return WatchImport.Rejected(WatchImportError.WrongFormat)
        if (array.size > WatchLimits.MAX_ENTRIES) return WatchImport.Rejected(WatchImportError.TooManyEntries)

        val entries = ArrayList<WatchEntry>(array.size)
        val ids = HashSet<String>()
        var skipped = 0
        for ((index, element) in array.withIndex()) {
            val entry = decodeEntry(element, index)
            if (entry == null || !ids.add(entry.id)) skipped++ else entries += entry
        }
        return WatchImport.Accepted(entries, skipped)
    }

    internal fun decodeEntry(element: JsonElement, index: Int, withSnooze: Boolean = false): WatchEntry? {
        val o = element as? JsonObject ?: return null
        val text = o.required("text")?.trim() ?: return null
        val id = if ("id" in o) o.required("id") ?: return null else "import-${index + 1}"
        val kind = o.enumOf("kind", EntryKind.Word, EntryKind.entries) ?: return null
        val match = o.enumOf("match", if (kind == EntryKind.Word) MatchMode.Inflected else MatchMode.Exact, MatchMode.entries) ?: return null
        val severity = o.enumOf("severity", WatchSeverity.Warn, WatchSeverity.entries) ?: return null
        val intent = o.enumOf("intent", WatchIntent.Watch, WatchIntent.entries) ?: return null
        val scope = o.enumOf("scope", WatchScope.Both, WatchScope.entries) ?: return null
        val obfuscation = o.enumOf("obfuscation", Obfuscation.Standard, Obfuscation.entries) ?: return null
        val enabled = when (val v = o["enabled"]) {
            null -> true
            is JsonPrimitive -> if (v.isString) return null else v.booleanOrNull ?: return null
            else -> return null
        }
        val note = when (val v = o["note"]) {
            null, JsonNull -> null
            is JsonPrimitive -> if (v.isString) v.content else return null
            else -> return null
        }
        val exceptions = when (val v = o["exceptions"]) {
            null, JsonNull -> emptyList()
            is JsonArray -> v.map { x -> (x as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null }
            else -> return null
        }
        val snooze = if (withSnooze) {
            when (val v = o["snoozeUntil"]) {
                null, JsonNull -> null
                is JsonPrimitive -> if (v.isString) return null else Instant.fromEpochMilliseconds(v.longOrNull ?: return null)
                else -> return null
            }
        } else {
            null
        }
        val entry = WatchEntry(id, text, kind, match, severity, intent, scope, obfuscation, exceptions, note, enabled, snooze).withoutInvisible()
        return if (entry.problem() == null) entry else null
    }

    internal fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

    internal fun JsonObject.required(key: String): String? = string(key)

    private fun <E : Enum<E>> JsonObject.enumOf(key: String, default: E, values: List<E>): E? {
        val v = this[key] ?: return default
        if (v is JsonNull) return default
        val s = (v as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
        return values.firstOrNull { it.name.equals(s, ignoreCase = true) }
    }

    internal fun nestingDepth(text: String): Int {
        var depth = 0
        var max = 0
        var inString = false
        var escaped = false
        for (c in text) {
            if (inString) {
                if (escaped) escaped = false else if (c == '\\') escaped = true else if (c == '"') inString = false
            } else when (c) {
                '"' -> inString = true
                '{', '[' -> {
                    depth++
                    if (depth > max) max = depth
                    if (max > MAX_DEPTH) return max
                }
                '}', ']' -> depth--
            }
        }
        return max
    }
}
