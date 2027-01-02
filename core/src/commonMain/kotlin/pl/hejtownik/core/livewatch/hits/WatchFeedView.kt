package pl.hejtownik.core.livewatch.hits

import pl.hejtownik.core.watch.ContentKind
import pl.hejtownik.core.watch.EntryKind
import pl.hejtownik.core.watch.MatchMode
import pl.hejtownik.core.watch.Snippet
import pl.hejtownik.core.watch.WatchIntent
import pl.hejtownik.core.watch.WatchLimits
import pl.hejtownik.core.watch.WatchList
import pl.hejtownik.core.watch.WatchSeverity
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

data class WatchReason(val entryId: String, val entryText: String, val entryKind: EntryKind, val mode: MatchMode, val matched: String?) {
    override fun toString(): String = "WatchReason(redacted)"
}

sealed interface WatchFeedItem {
    val key: String
    val at: Instant
    val severity: WatchSeverity
    val intent: WatchIntent
}

data class WatchCardView(
    override val key: String,
    val kind: ContentKind,
    val contentId: String,
    val postSlug: String?,
    val author: String?,
    override val at: Instant,
    override val severity: WatchSeverity,
    override val intent: WatchIntent,
    val snippet: Snippet,
    val snippetInTitle: Boolean,
    val reasons: List<WatchReason>,
    val deleted: Boolean = false,
) : WatchFeedItem {
    override fun toString(): String = "WatchCardView(kind=$kind, severity=$severity, reasons=${reasons.size})"
}

data class WatchSeriesView(val author: String, val members: List<WatchCardView>) : WatchFeedItem {
    override val key: String get() = "series:" + author.lowercase()
    override val at: Instant get() = members.first().at
    override val severity: WatchSeverity get() = members.maxOf { it.severity }
    override val intent: WatchIntent get() = if (members.any { it.intent == WatchIntent.Act }) WatchIntent.Act else WatchIntent.Watch

    override fun toString(): String = "WatchSeriesView(members=${members.size})"
}

object WatchFeedView {
    const val SERIES_AFTER = 5

    val SERIES_WINDOW: Duration = 10.minutes

    val HOUR: Duration = 1.hours

    fun build(snapshot: WatchHitsSnapshot, list: WatchList, now: Instant, maxAge: Duration = WatchHits.DEFAULT_MAX_AGE): List<WatchFeedItem> {
        val entries = list.entries.associateBy { it.id }
        val cards = snapshot.hits.mapNotNull { record ->
            val match = record.match
            if (now - record.scannedAt > maxAge) return@mapNotNull null
            val author = match.authorName
            val slug = match.postSlug
            if (author != null && list.isAuthorIgnored(author, now)) return@mapNotNull null
            if (slug != null && list.isPostIgnored(slug, now)) return@mapNotNull null
            val reasons = match.entryIds.take(WatchLimits.MAX_MATCHED_HITS).mapIndexedNotNull { i, id ->
                val entry = entries[id]?.takeIf { it.enabled && !it.isSnoozedAt(now) } ?: return@mapIndexedNotNull null
                WatchReason(id, entry.text, entry.kind, entry.match, match.matched.getOrNull(i))
            }
            if (reasons.isEmpty()) return@mapNotNull null
            val shown = reasons.map { entries.getValue(it.entryId) }
            WatchCardView(
                key = record.key,
                kind = match.contentKind,
                contentId = match.contentId,
                postSlug = match.postSlug,
                author = match.authorName,
                at = record.at,
                severity = shown.maxOf { it.severity },
                intent = if (shown.any { it.intent == WatchIntent.Act }) WatchIntent.Act else WatchIntent.Watch,
                snippet = match.snippet,
                snippetInTitle = match.snippetInTitle,
                reasons = reasons,
                deleted = record.deleted,
            )
        }
        return order(withSeries(cards))
    }

    fun inLastHour(items: List<WatchFeedItem>, now: Instant): Int {
        var count = 0
        for (item in items) {
            when (item) {
                is WatchCardView -> if (now - item.at <= HOUR) count++
                is WatchSeriesView -> count += item.members.count { now - it.at <= HOUR }
            }
        }
        return count
    }

    private fun withSeries(cards: List<WatchCardView>): List<WatchFeedItem> {
        val byAuthor = cards.groupBy { it.author?.lowercase() }
        val out = ArrayList<WatchFeedItem>(cards.size)
        for ((author, group) in byAuthor) {
            if (author == null) {
                out += group
                continue
            }
            val sorted = group.sortedByDescending { it.at }
            var i = 0
            while (i < sorted.size) {
                val newest = sorted[i].at
                var end = i
                while (end < sorted.size && newest - sorted[end].at <= SERIES_WINDOW) end++
                if (end - i > SERIES_AFTER) {
                    out += WatchSeriesView(sorted[i].author ?: author, sorted.subList(i, end))
                    i = end
                } else {
                    out += sorted[i]
                    i++
                }
            }
        }
        return out
    }

    private fun order(items: List<WatchFeedItem>): List<WatchFeedItem> =
        items.sortedWith(compareByDescending<WatchFeedItem> { it.severity }.thenByDescending { it.at }.thenBy { it.key })
}
