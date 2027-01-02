package pl.hejtownik.android.watch

import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.android.profile.ViewerAccount
import pl.hejtownik.core.auth.SecretStore
import pl.hejtownik.core.model.ModeratorLevel
import pl.hejtownik.core.watch.EntryKind
import pl.hejtownik.core.watch.IgnoredAuthor
import pl.hejtownik.core.watch.IgnoredPost
import pl.hejtownik.core.watch.MatchMode
import pl.hejtownik.core.watch.WatchEntry
import pl.hejtownik.core.watch.WatchIntent
import pl.hejtownik.core.watch.WatchList
import pl.hejtownik.core.watch.WatchSeverity
import kotlin.time.Clock
import kotlin.time.Instant

internal val WatchNow: Instant = Instant.fromEpochMilliseconds(1_800_000_000_000L)

internal class FixedClock(var at: Instant = WatchNow) : Clock {
    override fun now(): Instant = at
}

internal class MemorySecrets : SecretStore {
    val values = linkedMapOf<String, String>()
    var failWrites = false
    var reads = 0

    val unreadable = mutableSetOf<String>()
    val unwritable = mutableSetOf<String>()

    override suspend fun read(key: String): String? {
        reads++
        return if (key in unreadable) null else values[key]
    }

    override suspend fun write(key: String, value: String) {
        if (!failWrites && key !in unwritable) values[key] = value
    }

    override suspend fun remove(key: String) {
        values.remove(key)
    }
}

internal fun moderator(name: String = "Mod_A", level: ModeratorLevel = ModeratorLevel.Moderator1) = ViewerAccount(
    username = name, avatarUrl = null, backgroundUrl = null, rank = null, rankColorHex = null,
    verified = false, sponsor = false, exSponsor = false, moderatorLevel = level,
)

internal fun viewerOf(name: String = "Mod_A", level: ModeratorLevel = ModeratorLevel.Moderator1) = ViewerStore().also { it.setAccount(moderator(name, level)) }

internal fun entry(
    id: String,
    text: String,
    intent: WatchIntent = WatchIntent.Watch,
    severity: WatchSeverity = WatchSeverity.Warn,
    match: MatchMode = MatchMode.Exact,
    kind: EntryKind = EntryKind.Word,
) = WatchEntry(id = id, text = text, kind = kind, match = match, severity = severity, intent = intent)

internal fun sampleList() = WatchList(
    entries = listOf(
        entry("a", "alfa", WatchIntent.Act, WatchSeverity.Alert),
        entry("b", "beta"),
        entry("c", "gamma delta", kind = EntryKind.Phrase),
    ),
    ignoredAuthors = listOf(IgnoredAuthor("jan_k", WatchNow + kotlin.time.Duration.parse("2d")), IgnoredAuthor("stały", null)),
    ignoredPosts = listOf(IgnoredPost("wątek-1", WatchNow + kotlin.time.Duration.parse("1d"))),
)
