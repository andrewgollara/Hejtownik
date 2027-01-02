package pl.hejtownik.android.commandcenter

import pl.hejtownik.core.livewatch.hot.Heat
import pl.hejtownik.core.livewatch.hot.HotSpot
import pl.hejtownik.core.livewatch.hot.HotSpotsSnapshot
import pl.hejtownik.core.livewatch.hot.HotThread
import pl.hejtownik.core.livewatch.hot.HotThreadsSnapshot
import pl.hejtownik.core.livewatch.hot.SpotKind
import pl.hejtownik.core.livewatch.source.LiveDecision
import pl.hejtownik.core.livewatch.source.StreamState
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

internal object HotFixtures {
    val now: Instant = Instant.fromEpochMilliseconds(1_800_000_000_000L)

    val threads = HotThreadsSnapshot(
        threads = listOf(
            HotThread("demo-wpis-12", "Awantura w komentarzach pod recenzją filmu", comments = 26, authors = 11, explicit = 7, reports = 3, previous = 4, heat = Heat.Burning),
            HotThread("demo-wpis-31", "Jak parzyć herbatę, żeby nie była gorzka", comments = 12, authors = 6, explicit = 0, reports = 0, previous = 9, heat = Heat.Warming),
            HotThread("demo-wpis-7", null, comments = 17, authors = 9, explicit = 2, reports = 0, previous = null, heat = Heat.Hot),
        ),
        atLeast = false,
    )

    val spots = HotSpotsSnapshot(
        spots = listOf(
            HotSpot(SpotKind.Community, "rowery", count = 14, expected = 3, reports = 2, hot = true),
            HotSpot(SpotKind.Tag, "rower", count = 12, expected = 2, reports = 2, hot = true),
            HotSpot(SpotKind.Community, "kuchnia", count = 6, expected = 7, reports = 0, hot = false),
            HotSpot(SpotKind.Tag, "przepis", count = 4, expected = 4, reports = 0, hot = false),
        ),
        baselineKnown = true,
        observed = 3.hours,
    )

    val spotsWithoutBaseline = HotSpotsSnapshot(
        spots = listOf(HotSpot(SpotKind.Community, "rowery", 9, null, 1, false), HotSpot(SpotKind.Tag, "przepis", 3, null, 0, false)),
        baselineKnown = false,
        observed = 75.minutes,
    )

    private val moderators = listOf("demo_mod_ala", "demo_mod_bruno", "demo_mod_celina")

    fun decision(n: Int, ago: Duration, rejected: Boolean = false, actions: List<String> = listOf("deleted"), waited: Duration? = 40.minutes) =
        LiveDecision("d$n", now - ago, rejected, actions, null, reportedAt = waited?.let { now - ago - it }, moderator = moderators[n % moderators.size])

    val decisions = StreamState(
        items = (1..40).map { n ->
            decision(
                n,
                ago = (n * 33).minutes,
                rejected = n % 5 == 0,
                actions = when (n % 4) {
                    0 -> listOf("deleted", "warning")
                    1 -> listOf("deleted")
                    2 -> listOf("moderator-note")
                    else -> listOf("deleted", "ban")
                },
                waited = (10 + n * 3).minutes,
            )
        } + decision(41, ago = 25.hours),
        updatedAt = now - 20.seconds,
        revision = 1,
    )
}
