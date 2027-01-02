package pl.hejtownik.core.livewatch.hot

import pl.hejtownik.core.livewatch.HistoryMetric
import pl.hejtownik.core.livewatch.HistoryResolution
import pl.hejtownik.core.livewatch.LiveHistory
import pl.hejtownik.core.livewatch.source.LivePost
import kotlin.math.roundToInt
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

object HotSpotRules {
    val WINDOW: Duration = 3.hours

    const val MIN_SHOWN: Int = 2

    const val MIN_HOT: Int = 4

    const val RISE_FACTOR: Double = 2.0

    const val MIN_RISE: Int = 3

    val MIN_BASELINE: Duration = 2.hours

    const val TOP: Int = 6
}

enum class SpotKind { Community, Tag }

enum class SpotTrend { Up, Same, Down, Unknown }

data class HotSpot(
    val kind: SpotKind,
    val name: String,
    val count: Int,
    val expected: Int?,
    val reports: Int,
    val hot: Boolean,
) {
    val trend: SpotTrend
        get() = when {
            expected == null -> SpotTrend.Unknown
            count > expected -> SpotTrend.Up
            count < expected -> SpotTrend.Down
            else -> SpotTrend.Same
        }
}

data class HotSpotsSnapshot(val spots: List<HotSpot>, val baselineKnown: Boolean, val observed: Duration) {
    companion object {
        val Empty = HotSpotsSnapshot(emptyList(), baselineKnown = false, observed = Duration.ZERO)
    }
}

object HotSpots {
    fun compute(history: LiveHistory, posts: List<LivePost>, now: Instant): HotSpotsSnapshot {
        val bucket = LiveHistory.FINE_MS
        val end = Instant.fromEpochMilliseconds(now.toEpochMilliseconds().floorDiv(bucket) * bucket)
        val from = end - HotSpotRules.WINDOW
        val before = from - HotSpotRules.WINDOW
        val observedNow = observed(history, from, end)
        val observedBefore = observed(history, before, from)
        val baselineKnown = observedBefore >= HotSpotRules.MIN_BASELINE
        val spots = HistoryMetric.entries.filter { it.labelled }.flatMap { metric ->
            val kind = if (metric == HistoryMetric.CommunityPosts) SpotKind.Community else SpotKind.Tag
            history.labels(metric, from, end).mapNotNull { label ->
                val count = total(history, metric, label, from, end)
                if (count < HotSpotRules.MIN_SHOWN) return@mapNotNull null
                val expected = if (baselineKnown && observedNow > Duration.ZERO) {
                    (total(history, metric, label, before, from) * (observedNow / observedBefore)).roundToInt()
                } else {
                    null
                }
                HotSpot(
                    kind = kind,
                    name = label,
                    count = count,
                    expected = expected,
                    reports = reports(posts, kind, label, from),
                    hot = expected != null && count >= HotSpotRules.MIN_HOT && count >= HotSpotRules.RISE_FACTOR * expected && count - expected >= HotSpotRules.MIN_RISE,
                )
            }
        }.sortedWith(compareByDescending<HotSpot> { it.hot }.thenByDescending { it.count }.thenBy { it.kind }.thenBy { it.name })
        return HotSpotsSnapshot(spots.take(HotSpotRules.TOP), baselineKnown, observedNow)
    }

    fun usableLabel(name: String?): String? = name?.trim()?.takeIf { LiveHistory.isUsableLabel(it) }

    private fun observed(history: LiveHistory, from: Instant, to: Instant): Duration =
        history.spans(HistoryMetric.Posts, HistoryResolution.Fine, from, to)
            .filter { it.value != null }
            .fold(Duration.ZERO) { sum, span -> sum + span.observed }

    private fun total(history: LiveHistory, metric: HistoryMetric, label: String, from: Instant, to: Instant): Int =
        history.spans(metric, HistoryResolution.Fine, from, to, label).sumOf { it.value ?: 0 }

    private fun reports(posts: List<LivePost>, kind: SpotKind, name: String, from: Instant): Int =
        posts.filter { it.at >= from }.filter { post ->
            when (kind) {
                SpotKind.Community -> post.community == name
                SpotKind.Tag -> name in post.tags
            }
        }.sumOf { it.flags.pendingReports }
}
