package pl.hejtownik.core.livewatch.hot

import pl.hejtownik.core.livewatch.source.LiveComment
import pl.hejtownik.core.livewatch.source.LivePost
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

object HotThreadRules {
    val WINDOW: Duration = 15.minutes

    const val MIN_COMMENTS: Int = 8

    const val MIN_AUTHORS: Int = 4

    const val HOT_FACTOR: Int = 2
    const val BURNING_FACTOR: Int = 4

    const val TOP: Int = 5

    const val EXPLICIT_NOTICE_PERCENT: Int = 25
}

enum class Heat { Warming, Hot, Burning }

data class HotThread(
    val slug: String,
    val title: String?,
    val comments: Int,
    val authors: Int,
    val explicit: Int,
    val reports: Int,
    val previous: Int?,
    val heat: Heat,
) {
    val explicitPercent: Int get() = if (comments == 0) 0 else explicit * 100 / comments

    override fun toString(): String = "HotThread(comments=$comments, authors=$authors, heat=$heat)"
}

data class HotThreadsSnapshot(val threads: List<HotThread>, val atLeast: Boolean) {
    companion object {
        val Empty = HotThreadsSnapshot(emptyList(), atLeast = true)
    }
}

object HotThreads {
    fun compute(comments: List<LiveComment>, posts: List<LivePost>, now: Instant, reach: Instant?, overflowed: Boolean): HotThreadsSnapshot {
        val windowStart = now - HotThreadRules.WINDOW
        val beforeStart = now - HotThreadRules.WINDOW * 2
        val fresh = comments.filter { it.postSlug != null && it.at > windowStart && it.at <= now + Slack }
        val earlier = comments.filter { it.postSlug != null && it.at > beforeStart && it.at <= windowStart }
        val previousKnown = reach != null && reach <= beforeStart && !overflowed
        val titles = posts.associate { it.slug to it.title }
        val earlierBySlug = earlier.groupingBy { it.postSlug }.eachCount()
        val threads = fresh.groupBy { it.postSlug!! }.mapNotNull { (slug, group) ->
            val authors = group.map { it.author.lowercase() }.toSet().size
            val heat = heatOf(group.size, authors) ?: return@mapNotNull null
            HotThread(
                slug = slug,
                title = group.firstNotNullOfOrNull { it.postTitle } ?: titles[slug]?.takeIf { it.isNotEmpty() },
                comments = group.size,
                authors = authors,
                explicit = group.count { it.flags.explicitLanguage },
                reports = group.sumOf { it.flags.pendingReports },
                previous = if (previousKnown) earlierBySlug[slug] ?: 0 else null,
                heat = heat,
            )
        }.sortedWith(compareByDescending<HotThread> { it.heat }.thenByDescending { it.comments }.thenByDescending { it.authors }.thenBy { it.slug })
        return HotThreadsSnapshot(threads.take(HotThreadRules.TOP), atLeast = reach == null || reach > windowStart || overflowed)
    }

    fun heatOf(comments: Int, authors: Int): Heat? {
        val times = maxOf(comments / HotThreadRules.MIN_COMMENTS, authors / HotThreadRules.MIN_AUTHORS)
        return when {
            times >= HotThreadRules.BURNING_FACTOR -> Heat.Burning
            times >= HotThreadRules.HOT_FACTOR -> Heat.Hot
            times >= 1 -> Heat.Warming
            else -> null
        }
    }

    private val Slack = 5.minutes
}
