package pl.hejtownik.android.commandcenter

import pl.hejtownik.core.livewatch.source.LiveComment
import pl.hejtownik.core.livewatch.source.LiveFlags
import pl.hejtownik.core.livewatch.source.LivePost
import pl.hejtownik.core.livewatch.source.LiveReport
import pl.hejtownik.core.livewatch.source.ReportsState
import pl.hejtownik.core.livewatch.source.StreamState
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

internal object CommandCenterWidgetFixtures {
    fun report(
        uuid: String,
        at: Instant?,
        type: String? = "post",
        identifier: String? = "wpis-$uuid",
        reason: String? = "spam-flood",
        auto: Boolean = false,
        bot: String? = null,
        confidence: Int? = null,
    ) = LiveReport(uuid, at, type, identifier, reason, auto, bot, confidence, null)

    fun livePost(
        uuid: String,
        at: Instant,
        title: String = "Wpis testowy $uuid",
        author: String = "autor_a",
        flags: LiveFlags = LiveFlags(),
    ) = LivePost(uuid, "wpis-$uuid", at, author, title, "Krótki opis wpisu $uuid.", "ogolne", listOf("test"), flags)

    fun liveComment(
        uuid: String,
        at: Instant,
        author: String = "autor_b",
        postSlug: String? = "wpis-p1",
        flags: LiveFlags = LiveFlags(),
    ) = LiveComment(uuid, postSlug, at, author, "Wpis testowy p1", "Krótki komentarz $uuid.", flags)

    fun queue(now: Instant) = ReportsState(
        total = 14,
        updatedAt = now - 5.seconds,
        items = listOf(
            report("r1", now - 8.minutes, reason = "harassment-and-aggression", bot = "resolved", confidence = 87),
            report("r2", now - 20.minutes, identifier = "wpis-r1", reason = "harassment-and-aggression", bot = "resolved", confidence = 91),
            report("r3", now - 50.minutes, type = "post_comment", identifier = "kom-r3", reason = "spam-flood", auto = true, bot = "rejected", confidence = 64),
            report("r4", now - 3.hours, identifier = "wpis-r4", reason = "inappropriate-content"),
            report("r5", now - 7.hours, identifier = "wpis-r5", reason = "false-information", bot = "resolved", confidence = 55),
            report("r6", now - 8.hours, identifier = "wpis-r6", reason = "wrong-tags"),
            report("r7", now - 9.hours, type = "user", identifier = "ktos", reason = "spam-flood"),
        ),
    )

    fun posts(now: Instant) = StreamState(
        items = listOf(
            livePost("p1", now - 40.seconds, flags = LiveFlags(explicitLanguage = true, pendingReports = 2)),
            livePost("p2", now - 3.minutes, flags = LiveFlags(nsfw = true, controversial = true)),
            livePost("p3", now - 9.minutes, flags = LiveFlags(warContent = true)),
            livePost("p4", now - 15.minutes),
        ),
        updatedAt = now - 9.seconds,
        revision = 1,
    )

    fun comments(now: Instant) = StreamState(
        items = listOf(
            liveComment("c1", now - 25.seconds, flags = LiveFlags(explicitLanguage = true)),
            liveComment("c2", now - 2.minutes),
            liveComment("c3", now - 6.minutes, flags = LiveFlags(deleted = true)),
            liveComment("c4", now - 12.minutes, postSlug = null),
        ),
        updatedAt = now - 11.seconds,
        revision = 1,
    )

    fun widgets(now: Instant) = LiveWidgets(queue(now), posts(now), comments(now))

    val Minute: Duration = 1.minutes
}

internal fun healthySource(now: Instant, last: Duration? = 5.seconds, interval: Duration = 20.seconds, failures: Int = 0, failure: pl.hejtownik.core.livewatch.FailureKind? = null, availability: pl.hejtownik.core.livewatch.SourceAvailability = pl.hejtownik.core.livewatch.SourceAvailability.Active) =
    pl.hejtownik.core.livewatch.SourceStatus(last?.let { now - it }, now + interval, failures, failure, interval, availability)
