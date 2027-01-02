package pl.hejtownik.core.watch

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlin.time.Instant

enum class WatchListError { TooLarge, NotJson, WrongFormat, UnsupportedVersion }

sealed interface WatchListLoad {
    class Loaded(val list: WatchList, val skipped: Int) : WatchListLoad

    class Unreadable(val reason: WatchListError) : WatchListLoad
}

object WatchListCodec {

    const val FORMAT = "hejtownik-watch-list"

    fun encode(list: WatchList): String = buildJsonObject {
        put("format", FORMAT)
        put("version", WatchList.CURRENT_VERSION)
        put("entries", buildJsonArray { list.entries.forEach { add(WatchCodec.encodeEntry(it, withSnooze = true)) } })
        put(
            "ignoredAuthors",
            buildJsonArray {
                for (a in list.ignoredAuthors) {
                    add(
                        buildJsonObject {
                            put("username", a.username)
                            a.until?.let { put("until", it.toEpochMilliseconds()) }
                        },
                    )
                }
            },
        )
        put(
            "ignoredPosts",
            buildJsonArray {
                for (p in list.ignoredPosts) {
                    add(
                        buildJsonObject {
                            put("slug", p.slug)
                            put("until", p.until.toEpochMilliseconds())
                        },
                    )
                }
            },
        )
    }.toString()

    fun decode(text: String): WatchListLoad = decode(text, WatchList.CURRENT_VERSION) { _, _ -> null }

    internal fun decode(text: String, current: Int, migrate: (Int, JsonObject) -> JsonObject?): WatchListLoad {
        if (text.length > WatchLimits.MAX_LIST_BYTES || text.encodeToByteArray().size > WatchLimits.MAX_LIST_BYTES) {
            return WatchListLoad.Unreadable(WatchListError.TooLarge)
        }
        if (WatchCodec.nestingDepth(text) > WatchCodec.MAX_DEPTH) return WatchListLoad.Unreadable(WatchListError.NotJson)
        val parsed = try {
            Json.parseToJsonElement(text)
        } catch (e: IllegalArgumentException) {
            return WatchListLoad.Unreadable(WatchListError.NotJson)
        }
        var root = parsed as? JsonObject ?: return WatchListLoad.Unreadable(WatchListError.WrongFormat)
        if (text(root["format"]) != FORMAT) return WatchListLoad.Unreadable(WatchListError.WrongFormat)
        var version = (root["version"] as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull ?: return WatchListLoad.Unreadable(WatchListError.WrongFormat)
        if (version < 1) return WatchListLoad.Unreadable(WatchListError.WrongFormat)
        if (version > current) return WatchListLoad.Unreadable(WatchListError.UnsupportedVersion)
        while (version < current) {
            root = migrate(version, root) ?: return WatchListLoad.Unreadable(WatchListError.UnsupportedVersion)
            version++
        }

        var skipped = 0
        val entries = ArrayList<WatchEntry>()
        val ids = HashSet<String>()
        for ((index, element) in (root["entries"] as? JsonArray ?: JsonArray(emptyList())).withIndex()) {
            val entry = if (entries.size >= WatchLimits.MAX_ENTRIES) null else WatchCodec.decodeEntry(element, index, withSnooze = true)
            if (entry == null || !ids.add(entry.id)) skipped++ else entries += entry
        }
        val authors = ArrayList<IgnoredAuthor>()
        for (element in root["ignoredAuthors"] as? JsonArray ?: JsonArray(emptyList())) {
            val o = element as? JsonObject
            val name = o?.let { text(it["username"]) }?.trim()
            val until = readTime(o?.get("until"))
            if (o == null || name.isNullOrEmpty() || name.length > WatchLimits.MAX_ID || until.bad) skipped++ else authors += IgnoredAuthor(name, until.value)
        }
        val posts = ArrayList<IgnoredPost>()
        for (element in root["ignoredPosts"] as? JsonArray ?: JsonArray(emptyList())) {
            val o = element as? JsonObject
            val slug = o?.let { text(it["slug"]) }?.trim()
            val until = readTime(o?.get("until"))
            val end = until.value
            if (o == null || slug.isNullOrEmpty() || slug.length > WatchLimits.MAX_ID || until.bad || end == null) skipped++ else posts += IgnoredPost(slug, end)
        }
        val keptAuthors = authors.takeLast(WatchLimits.MAX_IGNORED_AUTHORS)
        val keptPosts = posts.takeLast(WatchLimits.MAX_IGNORED_POSTS)
        skipped += authors.size - keptAuthors.size + posts.size - keptPosts.size
        return WatchListLoad.Loaded(WatchList(WatchList.CURRENT_VERSION, entries, keptAuthors, keptPosts), skipped)
    }

    private fun text(e: JsonElement?): String? = (e as? JsonPrimitive)?.takeIf { it.isString }?.content

    private class Time(val value: Instant?, val bad: Boolean)

    private fun readTime(e: JsonElement?): Time = when (e) {
        null, JsonNull -> Time(null, false)
        is JsonPrimitive -> {
            val millis = if (e.isString) null else e.longOrNull
            if (millis == null) Time(null, true) else Time(Instant.fromEpochMilliseconds(millis), false)
        }
        else -> Time(null, true)
    }
}
