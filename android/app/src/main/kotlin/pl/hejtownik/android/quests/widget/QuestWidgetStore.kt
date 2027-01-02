package pl.hejtownik.android.quests.widget

import kotlin.time.Instant

data class QuestWidgetCounters(
    val day: String? = null,
    val requestsToday: Int = 0,
    val notBefore: Instant? = null,
)

interface QuestWidgetStore {
    suspend fun snapshot(): QuestWidgetSnapshot?
    suspend fun writeSnapshot(snapshot: QuestWidgetSnapshot)
    suspend fun markFailed()
    suspend fun counters(): QuestWidgetCounters
    suspend fun writeCounters(counters: QuestWidgetCounters)
    suspend fun clearSnapshot()
}
