package pl.hejtownik.core.livewatch.hits

import pl.hejtownik.core.livewatch.TestEpoch
import pl.hejtownik.core.livewatch.source.LiveComment
import pl.hejtownik.core.livewatch.source.LiveFlags
import pl.hejtownik.core.livewatch.source.LivePost
import pl.hejtownik.core.livewatch.source.ScanText
import pl.hejtownik.core.watch.EntryKind
import pl.hejtownik.core.watch.MatchMode
import pl.hejtownik.core.watch.Obfuscation
import pl.hejtownik.core.watch.WatchEntry
import pl.hejtownik.core.watch.WatchIntent
import pl.hejtownik.core.watch.WatchMatcher
import pl.hejtownik.core.watch.WatchSeverity
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Instant

internal class HandClock(var now: Instant = TestEpoch) : Clock {
    override fun now(): Instant = now

    fun advance(by: Duration) {
        now += by
    }
}

internal fun watchEntry(
    text: String,
    id: String = "e-$text",
    severity: WatchSeverity = WatchSeverity.Warn,
    intent: WatchIntent = WatchIntent.Watch,
    match: MatchMode = MatchMode.Exact,
    exceptions: List<String> = emptyList(),
) = WatchEntry(id = id, text = text, kind = EntryKind.Word, match = match, severity = severity, intent = intent, obfuscation = Obfuscation.Off, exceptions = exceptions)

internal fun matcherOf(vararg entries: WatchEntry): WatchMatcher = WatchMatcher.compile(entries.toList())

internal fun livePost(uuid: String, at: Instant, author: String = "demo_a", slug: String = "slug-$uuid") =
    LivePost(uuid, slug, at, author, "t", "e", null, emptyList(), LiveFlags())

internal fun liveComment(uuid: String, at: Instant, author: String = "demo_a", postSlug: String? = "slug-p") =
    LiveComment(uuid, postSlug, at, author, null, "e", LiveFlags())

internal fun textOf(body: String, title: String = "") = ScanText(title, body)
