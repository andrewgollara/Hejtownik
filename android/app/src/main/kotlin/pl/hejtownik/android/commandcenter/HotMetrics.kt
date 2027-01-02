package pl.hejtownik.android.commandcenter

import pl.hejtownik.core.livewatch.LiveHistory
import pl.hejtownik.core.livewatch.hot.HotSpots
import pl.hejtownik.core.livewatch.hot.HotSpotsSnapshot
import pl.hejtownik.core.livewatch.hot.HotThreads
import pl.hejtownik.core.livewatch.hot.HotThreadsSnapshot
import pl.hejtownik.core.livewatch.source.LiveFeed
import kotlin.time.Instant

internal object HotMetrics {
    fun threads(feed: LiveFeed, commentsCompleteFrom: Instant?, now: Instant): HotThreadsSnapshot {
        val comments = feed.comments.value
        val held = comments.items.map { it.at }
        val reach = commentsCompleteFrom?.let { from -> if (comments.items.size >= PulseLimits.COMMENT_CAPACITY && held.isNotEmpty()) maxOf(from, held.min()) else from }
        return HotThreads.compute(comments.items, feed.posts.value.items, now, reach, overflowed = comments.gaps > 0)
    }

    fun spots(feed: LiveFeed, history: LiveHistory, now: Instant): HotSpotsSnapshot = HotSpots.compute(history, feed.posts.value.items, now)
}
