package pl.hejtownik.core.watch

import kotlin.time.Instant

internal val NOW: Instant = Instant.fromEpochSeconds(1_800_000_000)

internal fun entry(
    text: String,
    match: MatchMode = MatchMode.Inflected,
    obfuscation: Obfuscation = Obfuscation.Standard,
    kind: EntryKind = EntryKind.Word,
    exceptions: List<String> = emptyList(),
    severity: WatchSeverity = WatchSeverity.Warn,
    intent: WatchIntent = WatchIntent.Watch,
    scope: WatchScope = WatchScope.Both,
    enabled: Boolean = true,
    snoozeUntil: Instant? = null,
    id: String = "e-$text-$match-$obfuscation",
): WatchEntry = WatchEntry(
    id = id,
    text = text,
    kind = kind,
    match = match,
    severity = severity,
    intent = intent,
    scope = scope,
    obfuscation = obfuscation,
    exceptions = exceptions,
    enabled = enabled,
    snoozeUntil = snoozeUntil,
)

internal fun comment(body: String) = WatchContent(ContentKind.Comment, null, body)

internal fun post(title: String?, body: String) = WatchContent(ContentKind.Post, title, body)

internal fun scan(entries: List<WatchEntry>, content: WatchContent, now: Instant = NOW): WatchScan =
    WatchMatcher.compile(entries).scan(content, now)

internal fun astral(codePoint: Int): String {
    val v = codePoint - 0x10000
    return charArrayOf((0xD800 + (v shr 10)).toChar(), (0xDC00 + (v and 0x3FF)).toChar()).concatToString()
}
