package pl.hejtownik.android.commandcenter

import androidx.compose.runtime.Immutable
import pl.hejtownik.core.livewatch.hits.WatchFeedItem

@Immutable
data class WatchFeedListView(val rows: List<WatchFeedItem>, val pending: Int, val shownKeys: List<String>) {
    override fun toString(): String = "WatchFeedListView(rows=${rows.size}, pending=$pending)"
}

object WatchFeedList {
    const val COLLAPSED = 6
    const val EXPANDED = 40

    fun view(latest: List<WatchFeedItem>, shown: List<String>, limit: Int, seen: Set<String> = emptySet()): WatchFeedListView {
        val byKey = latest.associateBy { it.key }
        val rows = shown.mapNotNull { byKey[it] }
        if (rows.isEmpty()) {
            val first = latest.take(limit)
            return WatchFeedListView(first, 0, first.map { it.key })
        }
        val known = shown.toHashSet()
        val floor = rows.minOf { it.at }
        return WatchFeedListView(rows, latest.count { it.key !in known && it.at >= floor && it.key !in seen }, shown)
    }

    fun showNew(latest: List<WatchFeedItem>, limit: Int): List<String> = latest.take(limit).map { it.key }
}
