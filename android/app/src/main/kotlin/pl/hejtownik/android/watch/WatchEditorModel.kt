package pl.hejtownik.android.watch

import pl.hejtownik.core.watch.ContentKind
import pl.hejtownik.core.watch.EntryKind
import pl.hejtownik.core.watch.MatchMode
import pl.hejtownik.core.watch.Obfuscation
import pl.hejtownik.core.watch.Snippet
import pl.hejtownik.core.watch.WatchCodec
import pl.hejtownik.core.watch.WatchContent
import pl.hejtownik.core.watch.WatchEntry
import pl.hejtownik.core.watch.WatchEntryProblem
import pl.hejtownik.core.watch.WatchImport
import pl.hejtownik.core.watch.WatchImportError
import pl.hejtownik.core.watch.WatchIntent
import pl.hejtownik.core.watch.WatchLimits
import pl.hejtownik.core.watch.stripInvisible
import pl.hejtownik.core.watch.WatchList
import pl.hejtownik.core.watch.WatchMatcher
import pl.hejtownik.core.watch.WatchScope
import pl.hejtownik.core.watch.WatchSeverity
import pl.hejtownik.core.watch.WatchStarterSet
import pl.hejtownik.core.watch.mergeImported
import pl.hejtownik.core.watch.problem
import kotlin.time.Instant

enum class WatchFilter { All, Act, Watch }

data class EntryDraft(
    val id: String? = null,
    val text: String = "",
    val kind: EntryKind = EntryKind.Word,
    val kindChosen: Boolean = false,
    val match: MatchMode = MatchMode.Inflected,
    val matchChosen: Boolean = false,
    val intent: WatchIntent = WatchIntent.Watch,
    val severity: WatchSeverity = WatchSeverity.Warn,
    val scope: WatchScope = WatchScope.Both,
    val obfuscation: Obfuscation = Obfuscation.Standard,
    val exceptions: String = "",
    val note: String = "",
    val enabled: Boolean = true,
    val snoozeUntil: Instant? = null,
) {
    override fun toString(): String = "EntryDraft(redacted)"

    fun withText(value: String): EntryDraft {
        val guessed = if (kindChosen) kind else guessKind(value)
        return copy(text = value, kind = guessed, match = if (matchChosen) match else defaultMatch(guessed))
    }

    fun withKind(value: EntryKind): EntryDraft = copy(kind = value, kindChosen = true, match = if (matchChosen) match else defaultMatch(value))

    fun withMatch(value: MatchMode): EntryDraft = copy(match = value, matchChosen = true)

    fun toEntry(entryId: String): WatchEntry = WatchEntry(
        id = entryId,
        text = stripInvisible(text).trim(),
        kind = kind,
        match = if (kind == EntryKind.Domain) MatchMode.Exact else match,
        severity = severity,
        intent = intent,
        scope = scope,
        obfuscation = if (kind == EntryKind.Domain) Obfuscation.Off else obfuscation,
        exceptions = stripInvisible(exceptions).split('\n', ',').map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
        note = stripInvisible(note).trim().ifEmpty { null },
        enabled = enabled,
        snoozeUntil = snoozeUntil,
    )

    companion object {
        fun of(entry: WatchEntry) = EntryDraft(
            id = entry.id,
            text = entry.text,
            kind = entry.kind,
            kindChosen = true,
            match = entry.match,
            matchChosen = true,
            intent = entry.intent,
            severity = entry.severity,
            scope = entry.scope,
            obfuscation = entry.obfuscation,
            exceptions = entry.exceptions.joinToString("\n"),
            note = entry.note.orEmpty(),
            enabled = entry.enabled,
            snoozeUntil = entry.snoozeUntil,
        )

        fun guessKind(value: String): EntryKind {
            val trimmed = value.trim()
            return when {
                trimmed.any { it.isWhitespace() } -> EntryKind.Phrase
                trimmed.length > 3 && '.' in trimmed.trim('.') -> EntryKind.Domain
                else -> EntryKind.Word
            }
        }

        fun defaultMatch(kind: EntryKind): MatchMode = if (kind == EntryKind.Word) MatchMode.Inflected else MatchMode.Exact
    }
}

enum class DraftWarning { ContainsMode, StrictObfuscation, PrefixMode }

class DraftCheck(val problem: WatchEntryProblem?, val duplicate: Boolean, val full: Boolean, val warnings: Set<DraftWarning>) {
    val ok: Boolean get() = problem == null && !duplicate && !full
    override fun toString(): String = "DraftCheck(problem=$problem, duplicate=$duplicate, full=$full)"
}

fun checkDraft(draft: EntryDraft, list: WatchList): DraftCheck {
    val entry = draft.toEntry(draft.id ?: CANDIDATE_ID)
    val others = list.entries.filter { it.id != draft.id }
    val duplicate = mergeImported(WatchList(entries = others), listOf(entry), counterIds()).duplicates > 0
    val warnings = buildSet {
        if (draft.kind != EntryKind.Domain) {
            if (draft.match == MatchMode.Contains) add(DraftWarning.ContainsMode)
            if (draft.match == MatchMode.Prefix) add(DraftWarning.PrefixMode)
            if (draft.obfuscation == Obfuscation.Strict) add(DraftWarning.StrictObfuscation)
        }
    }
    return DraftCheck(entry.problem(), duplicate, full = draft.id == null && list.entries.size >= WatchLimits.MAX_ENTRIES, warnings = warnings)
}

private const val CANDIDATE_ID = "draft"

internal fun counterIds(): () -> String {
    var next = 0
    return { "counted-${next++}" }
}

class WatchRow(
    val id: String,
    val text: String,
    val kind: EntryKind,
    val match: MatchMode,
    val severity: WatchSeverity,
    val intent: WatchIntent,
    val scope: WatchScope,
    val enabled: Boolean,
    val snoozedUntil: Instant?,
    val hasNote: Boolean,
    val hasExceptions: Boolean,
) {
    override fun toString(): String = "WatchRow(redacted)"
}

fun watchRows(list: WatchList, filter: WatchFilter, now: Instant): List<WatchRow> = list.entries
    .filter {
        when (filter) {
            WatchFilter.All -> true
            WatchFilter.Act -> it.intent == WatchIntent.Act
            WatchFilter.Watch -> it.intent == WatchIntent.Watch
        }
    }
    .sortedByDescending { it.severity.ordinal }
    .map {
        WatchRow(
            id = it.id,
            text = it.text,
            kind = it.kind,
            match = it.match,
            severity = it.severity,
            intent = it.intent,
            scope = it.scope,
            enabled = it.enabled,
            snoozedUntil = it.snoozeUntil?.takeIf { until -> it.isSnoozedAt(now) },
            hasNote = !it.note.isNullOrBlank(),
            hasExceptions = it.exceptions.isNotEmpty(),
        )
    }

class TesterHit(val entryText: String, val intent: WatchIntent, val severity: WatchSeverity, val matched: String) {
    override fun toString(): String = "TesterHit(redacted)"
}

class TesterResult(val hits: List<TesterHit>, val snippet: Snippet?, val clipped: Boolean) {
    override fun toString(): String = "TesterResult(hits=${hits.size})"
}

const val MAX_SAMPLE_CHARS = 1000

fun runTester(matcher: WatchMatcher, entries: List<WatchEntry>, sample: String, kind: ContentKind, now: Instant): TesterResult {
    if (sample.isBlank()) return TesterResult(emptyList(), null, false)
    val scan = matcher.scan(WatchContent(kind, null, sample.take(MAX_SAMPLE_CHARS)), now)
    val byId = entries.associateBy { it.id }
    val hits = scan.hits.map { hit -> TesterHit(byId[hit.entryId]?.text.orEmpty(), hit.intent, hit.severity, hit.matched) }
    return TesterResult(hits, scan.snippet, scan.clipped)
}

fun testDraft(draft: EntryDraft, sample: String, kind: ContentKind, now: Instant): TesterResult? {
    val entry = draft.toEntry(CANDIDATE_ID).copy(enabled = true, snoozeUntil = null)
    if (entry.problem() != null) return null
    return runTester(WatchMatcher.compile(listOf(entry)), listOf(entry), sample, kind, now)
}

enum class ImportRefusal { Empty, TooLarge, NotJson, WrongFormat, UnsupportedVersion, TooManyEntries, Unreadable }

class ImportPreview(val entries: List<WatchEntry>, val added: Int, val duplicates: Int, val overLimit: Int, val skipped: Int) {
    override fun toString(): String = "ImportPreview(added=$added, duplicates=$duplicates, overLimit=$overLimit, skipped=$skipped)"
}

sealed interface ImportOutcome {
    class Ready(val preview: ImportPreview) : ImportOutcome {
        override fun toString(): String = "Ready($preview)"
    }

    class Refused(val reason: ImportRefusal) : ImportOutcome
}

fun previewImport(text: String, list: WatchList): ImportOutcome {
    if (text.isBlank()) return ImportOutcome.Refused(ImportRefusal.Empty)
    return when (val read = WatchCodec.decode(text)) {
        is WatchImport.Rejected -> ImportOutcome.Refused(
            when (read.reason) {
                WatchImportError.TooLarge -> ImportRefusal.TooLarge
                WatchImportError.NotJson -> ImportRefusal.NotJson
                WatchImportError.WrongFormat -> ImportRefusal.WrongFormat
                WatchImportError.UnsupportedVersion -> ImportRefusal.UnsupportedVersion
                WatchImportError.TooManyEntries -> ImportRefusal.TooManyEntries
            },
        )
        is WatchImport.Accepted -> ImportOutcome.Ready(previewOf(read.entries, list, read.skipped))
    }
}

private fun previewOf(entries: List<WatchEntry>, list: WatchList, skipped: Int): ImportPreview {
    val merged = mergeImported(list, entries, counterIds())
    return ImportPreview(entries, merged.added, merged.duplicates, merged.overLimit, skipped)
}

class StarterPreview(val entries: List<WatchEntry>, val act: Int, val watch: Int, val added: Int, val duplicates: Int, val overLimit: Int) {
    override fun toString(): String = "StarterPreview(added=$added, duplicates=$duplicates, overLimit=$overLimit)"
}

fun previewStarter(list: WatchList): StarterPreview {
    val entries = WatchStarterSet.entries()
    val merged = mergeImported(list, entries, counterIds())
    return StarterPreview(
        entries = entries,
        act = entries.count { it.intent == WatchIntent.Act },
        watch = entries.count { it.intent == WatchIntent.Watch },
        added = merged.added,
        duplicates = merged.duplicates,
        overLimit = merged.overLimit,
    )
}

fun exportWatchText(list: WatchList): String = WatchCodec.encode(list.entries)

sealed interface WatchExport {
    class Text(val text: String) : WatchExport {
        override fun toString(): String = "Text(redacted)"
    }

    data object Empty : WatchExport

    data class TooLarge(val bytes: Int) : WatchExport
}

fun exportOf(list: WatchList): WatchExport {
    if (list.entries.isEmpty()) return WatchExport.Empty
    val text = exportWatchText(list)
    val bytes = text.encodeToByteArray().size
    return if (bytes > WatchLimits.MAX_IMPORT_BYTES) WatchExport.TooLarge(bytes) else WatchExport.Text(text)
}
