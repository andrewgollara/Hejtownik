package pl.hejtownik.android.commandcenter

import pl.hejtownik.core.livewatch.HistoryMetric
import pl.hejtownik.core.livewatch.LiveHistory
import pl.hejtownik.core.livewatch.hot.HotSpots
import pl.hejtownik.core.livewatch.source.LiveComment
import pl.hejtownik.core.livewatch.source.LiveItem
import pl.hejtownik.core.livewatch.source.LivePost
import pl.hejtownik.core.livewatch.source.ReportsState
import pl.hejtownik.core.livewatch.source.StreamState
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

internal class PulseRecorder(private val history: LiveHistory, private val clock: Clock) {
    private class Stream(val metric: HistoryMetric) {
        var seen: Set<String> = emptySet()
        var primed = false
        var complete: Instant? = null
    }

    private val posts = Stream(HistoryMetric.Posts)
    private val comments = Stream(HistoryMetric.Comments)

    val postsCompleteFrom: Instant? get() = posts.complete

    val commentsCompleteFrom: Instant? get() = comments.complete

    var openingTotal: Int? = null
        private set

    fun onReports(state: ReportsState) {
        val total = state.total ?: return
        val at = state.updatedAt ?: return
        if (openingTotal == null) openingTotal = total
        history.record(HistoryMetric.PendingReports, total, at = at)
    }

    fun onPosts(state: StreamState<LivePost>) {
        val pass = onStream(posts, state.items, state.updatedAt) ?: return
        recordPlaces(state.items.filter { it.key in pass.fresh }.filterIsInstance<LivePost>(), pass.coverage)
    }

    fun onComments(state: StreamState<LiveComment>) {
        onStream(comments, state.items, state.updatedAt)
    }

    private class Pass(val fresh: Set<String>, val coverage: Instant?)

    private fun onStream(stream: Stream, items: List<LiveItem>, updatedAt: Instant?): Pass? {
        if (updatedAt == null) return null
        val now = clock.now()
        val fresh = items.filter { it.key !in stream.seen }
        stream.seen = items.mapTo(HashSet(items.size)) { it.key }
        val keys = fresh.mapTo(HashSet(fresh.size)) { it.key }
        if (!stream.primed) {
            stream.primed = true
            val floor = now - WINDOW
            val oldest = items.mapNotNull { it.at }.minOrNull()
            stream.complete = oldest ?: (now - EMPTY_BASELINE_COVERS)
            val coverage = if (oldest == null || oldest <= floor) floor else ceilToBucket(oldest)
            val counts = HashMap<Long, Int>()
            for (item in fresh) {
                val at = item.at ?: continue
                if (at >= coverage) counts.merge(floorToBucket(at), 1, Int::plus)
            }
            var t = ceilToBucket(coverage).toEpochMilliseconds()
            while (t <= now.toEpochMilliseconds()) {
                counts.putIfAbsent(t, 0)
                t += BUCKET.inWholeMilliseconds
            }
            for ((bucket, count) in counts) history.raise(stream.metric, count, at = Instant.fromEpochMilliseconds(bucket))
            history.record(stream.metric, 0, at = now)
            return Pass(keys, coverage)
        }
        history.record(stream.metric, 0, at = now)
        for (item in fresh) history.record(stream.metric, 1, at = item.at ?: continue)
        return Pass(keys, null)
    }

    private fun recordPlaces(fresh: List<LivePost>, coverage: Instant?) {
        if (coverage == null) {
            for (post in fresh) {
                val at = post.at
                val community = HotSpots.usableLabel(post.community)
                if (community != null) history.record(HistoryMetric.CommunityPosts, 1, label = community, at = at)
                for (tag in post.tags.mapNotNull { HotSpots.usableLabel(it) }.distinct()) history.record(HistoryMetric.TagPosts, 1, label = tag, at = at)
            }
            return
        }
        val communities = HashMap<Pair<String, Long>, Int>()
        val tags = HashMap<Pair<String, Long>, Int>()
        for (post in fresh) {
            if (post.at < coverage) continue
            val bucket = floorToBucket(post.at)
            HotSpots.usableLabel(post.community)?.let { communities.merge(it to bucket, 1, Int::plus) }
            post.tags.mapNotNull { HotSpots.usableLabel(it) }.distinct().forEach { tags.merge(it to bucket, 1, Int::plus) }
        }
        for ((place, count) in communities) {
            val (community, bucket) = place
            val at = Instant.fromEpochMilliseconds(bucket)
            history.raise(HistoryMetric.CommunityPosts, count, at, label = community)
        }
        for ((place, count) in tags) {
            val (tag, bucket) = place
            val at = Instant.fromEpochMilliseconds(bucket)
            history.raise(HistoryMetric.TagPosts, count, at, label = tag)
        }
    }

    private fun floorToBucket(at: Instant): Long = at.toEpochMilliseconds().floorDiv(LiveHistory.FINE_MS) * LiveHistory.FINE_MS

    private fun ceilToBucket(at: Instant): Instant {
        val ms = at.toEpochMilliseconds()
        val bucket = LiveHistory.FINE_MS
        return Instant.fromEpochMilliseconds((ms + bucket - 1) / bucket * bucket)
    }

    private companion object {
        val WINDOW: Duration = 2.hours
        val BUCKET: Duration = Duration.parse("5m")
        val EMPTY_BASELINE_COVERS: Duration = 3.hours
    }
}
