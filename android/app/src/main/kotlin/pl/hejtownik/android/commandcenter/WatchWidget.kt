package pl.hejtownik.android.commandcenter

import androidx.compose.runtime.Immutable
import pl.hejtownik.core.livewatch.hits.WatchFeedItem
import pl.hejtownik.core.livewatch.hits.WatchFeedView
import pl.hejtownik.core.livewatch.hits.WatchHitsSnapshot
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

enum class WatchPresence { Hidden, Loading, NoList, Ready }

@Immutable
data class WatchWidgetState(
    val presence: WatchPresence,
    val items: List<WatchFeedItem> = emptyList(),
    val checked: Int = 0,
    val hitsLastHour: Int = 0,
    val alertSerial: Long = 0,
    val suggestions: Map<String, List<String>> = emptyMap(),
) {
    override fun toString(): String = "WatchWidgetState(presence=$presence, items=${items.size}, checked=$checked)"

    companion object {
        val Hidden = WatchWidgetState(WatchPresence.Hidden)

        private const val SUGGEST_AFTER = 3

        fun of(hits: WatchHitsSnapshot, list: WatchListState, now: Instant): WatchWidgetState {
            val ready = list as? WatchListState.Ready
            val presence = when {
                list is WatchListState.Loading -> WatchPresence.Loading
                ready == null || ready.list.entries.none { it.enabled } -> WatchPresence.NoList
                else -> WatchPresence.Ready
            }
            if (ready == null || presence != WatchPresence.Ready) return WatchWidgetState(presence, alertSerial = hits.alertSerial)
            val items = WatchFeedView.build(hits, ready.list, now)
            val suggestions = hits.falseAlarms
                .filter { now - it.at <= 7.days }
                .groupBy { it.entryId }
                .filterValues { it.size >= SUGGEST_AFTER }
                .mapValues { (_, alarms) -> alarms.takeLast(SUGGEST_AFTER).map { it.matched }.filter { it.isNotEmpty() } }
            return WatchWidgetState(presence, items, hits.checkedIn(now), WatchFeedView.inLastHour(items, now), hits.alertSerial, suggestions)
        }
    }
}
