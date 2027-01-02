package pl.hejtownik.core.bridge

import pl.hejtownik.core.watch.ContentKind
import pl.hejtownik.core.watch.EntryKind
import pl.hejtownik.core.watch.IgnoredAuthor
import pl.hejtownik.core.watch.IgnoredPost
import pl.hejtownik.core.watch.MatchMode
import pl.hejtownik.core.watch.Obfuscation
import pl.hejtownik.core.watch.WatchCodec
import pl.hejtownik.core.watch.WatchContent
import pl.hejtownik.core.watch.WatchEntry
import pl.hejtownik.core.watch.WatchEntryProblem
import pl.hejtownik.core.watch.WatchHit
import pl.hejtownik.core.watch.WatchImport
import pl.hejtownik.core.watch.WatchImportError
import pl.hejtownik.core.watch.WatchIntent
import pl.hejtownik.core.watch.WatchList
import pl.hejtownik.core.watch.WatchListCodec
import pl.hejtownik.core.watch.WatchListError
import pl.hejtownik.core.watch.WatchListLoad
import pl.hejtownik.core.watch.WatchMatcher
import pl.hejtownik.core.watch.WatchScan
import pl.hejtownik.core.watch.WatchScope
import pl.hejtownik.core.watch.WatchSeverity
import pl.hejtownik.core.watch.WatchStarterSet
import pl.hejtownik.core.watch.problem
import kotlin.time.Instant


object BridgeTime {
    const val NONE: Long = -1L
}

internal fun Instant?.toMillis(): Long = this?.toEpochMilliseconds() ?: BridgeTime.NONE

internal fun Long.toInstantOrNull(): Instant? = if (this < 0) null else Instant.fromEpochMilliseconds(this)

class BridgeWatchEntry(
    val id: String,
    val text: String,
    val kind: EntryKind,
    val match: MatchMode,
    val severity: WatchSeverity,
    val intent: WatchIntent,
    val scope: WatchScope,
    val obfuscation: Obfuscation,
    val exceptions: List<String>,
    val note: String?,
    val enabled: Boolean,
    val snoozeUntilMillis: Long,
)

class BridgeIgnoredAuthor(val username: String, val untilMillis: Long)

class BridgeIgnoredPost(val slug: String, val untilMillis: Long)

class BridgeWatchList(
    val entries: List<BridgeWatchEntry>,
    val ignoredAuthors: List<BridgeIgnoredAuthor>,
    val ignoredPosts: List<BridgeIgnoredPost>,
)

class BridgeHighlight(val start: Int, val end: Int)

class BridgeSnippet(val text: String, val highlights: List<BridgeHighlight>)

class BridgeWatchHit(val entryId: String, val severity: WatchSeverity, val intent: WatchIntent, val matched: String)

class BridgeWatchScan(
    val hits: List<BridgeWatchHit>,
    val severity: WatchSeverity?,
    val intent: WatchIntent?,
    val snippet: BridgeSnippet?,
    val snippetInTitle: Boolean,
    val clipped: Boolean,
) {
    val matched: Boolean get() = hits.isNotEmpty()
}

class BridgeWatchMatcher internal constructor(private val matcher: WatchMatcher) {
    val skipped: List<String> get() = matcher.skipped

    val isEmpty: Boolean get() = matcher.isEmpty

    fun scan(kind: ContentKind, title: String?, body: String, nowMillis: Long): BridgeWatchScan =
        matcher.scan(WatchContent(kind, title, body), Instant.fromEpochMilliseconds(nowMillis)).toBridge()
}

class BridgeWatchImportResult(val entries: List<BridgeWatchEntry>, val skipped: Int, val rejected: WatchImportError?) {
    val ok: Boolean get() = rejected == null
}

class BridgeWatchListResult(val list: BridgeWatchList?, val skipped: Int, val error: WatchListError?) {
    val ok: Boolean get() = error == null
}

object BridgeWatch {
    fun compile(entries: List<BridgeWatchEntry>): BridgeWatchMatcher = BridgeWatchMatcher(WatchMatcher.compile(entries.map { it.toCore() }))

    fun problem(entry: BridgeWatchEntry): WatchEntryProblem? = entry.toCore().problem()

    fun starterSet(): List<BridgeWatchEntry> = WatchStarterSet.entries().map { it.toBridge() }

    fun encodeEntries(entries: List<BridgeWatchEntry>): String = WatchCodec.encode(entries.map { it.toCore() })

    fun decodeEntries(text: String): BridgeWatchImportResult = when (val result = WatchCodec.decode(text)) {
        is WatchImport.Accepted -> BridgeWatchImportResult(result.entries.map { it.toBridge() }, result.skipped, null)
        is WatchImport.Rejected -> BridgeWatchImportResult(emptyList(), 0, result.reason)
    }

    fun encodeList(list: BridgeWatchList): String = WatchListCodec.encode(list.toCore())

    fun decodeList(text: String): BridgeWatchListResult = when (val result = WatchListCodec.decode(text)) {
        is WatchListLoad.Loaded -> BridgeWatchListResult(result.list.toBridge(), result.skipped, null)
        is WatchListLoad.Unreadable -> BridgeWatchListResult(null, 0, result.reason)
    }
}

internal fun WatchEntry.toBridge(): BridgeWatchEntry = BridgeWatchEntry(
    id, text, kind, match, severity, intent, scope, obfuscation, exceptions, note, enabled, snoozeUntil.toMillis(),
)

internal fun BridgeWatchEntry.toCore(): WatchEntry = WatchEntry(
    id = id,
    text = text,
    kind = kind,
    match = match,
    severity = severity,
    intent = intent,
    scope = scope,
    obfuscation = obfuscation,
    exceptions = exceptions,
    note = note,
    enabled = enabled,
    snoozeUntil = snoozeUntilMillis.toInstantOrNull(),
)

internal fun WatchList.toBridge(): BridgeWatchList = BridgeWatchList(
    entries.map { it.toBridge() },
    ignoredAuthors.map { BridgeIgnoredAuthor(it.username, it.until.toMillis()) },
    ignoredPosts.map { BridgeIgnoredPost(it.slug, it.until.toEpochMilliseconds()) },
)

internal fun BridgeWatchList.toCore(): WatchList = WatchList(
    entries = entries.map { it.toCore() },
    ignoredAuthors = ignoredAuthors.map { IgnoredAuthor(it.username, it.untilMillis.toInstantOrNull()) },
    ignoredPosts = ignoredPosts.map { IgnoredPost(it.slug, Instant.fromEpochMilliseconds(it.untilMillis)) },
)

internal fun WatchHit.toBridge(): BridgeWatchHit = BridgeWatchHit(entryId, severity, intent, matched)

internal fun WatchScan.toBridge(): BridgeWatchScan = BridgeWatchScan(
    hits = hits.map { it.toBridge() },
    severity = severity,
    intent = intent,
    snippet = snippet?.let { shown -> BridgeSnippet(shown.text, shown.highlights.map { BridgeHighlight(it.first, it.last + 1) }) },
    snippetInTitle = snippetInTitle,
    clipped = clipped,
)
