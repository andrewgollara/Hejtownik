package pl.hejtownik.core.livewatch.source

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.time.Instant

data class LiveBatch<T : LiveItem>(
    val fresh: List<T>,
    val at: Instant,
    val baseline: Boolean = false,
    val gap: Boolean = false,
    val missedAtLeast: Int = 0,
    val refreshed: List<T> = emptyList(),
)

data class LiveReportsSnapshot(
    val total: Int,
    val items: List<LiveReport>,
    val at: Instant,
)

enum class LiveCounter { PendingReports, BotPendingReports, Posts24h, UsersTotal }

data class CounterReading(val value: Int, val at: Instant, val capped: Boolean = false)

interface LiveFeedSink {
    fun posts(batch: LiveBatch<LivePost>)
    fun comments(batch: LiveBatch<LiveComment>)
    fun decisions(batch: LiveBatch<LiveDecision>)
    fun reports(snapshot: LiveReportsSnapshot)
    fun counter(counter: LiveCounter, reading: CounterReading)
}

data class StreamState<T : LiveItem>(
    val items: List<T> = emptyList(),
    val updatedAt: Instant? = null,
    val gaps: Int = 0,
    val missedAtLeast: Int = 0,
    val revision: Long = 0,
)

data class ReportsState(
    val total: Int? = null,
    val items: List<LiveReport> = emptyList(),
    val updatedAt: Instant? = null,
)

class LiveFeed(
    private val postCapacity: Int = 200,
    private val commentCapacity: Int = 400,
    private val decisionCapacity: Int = 100,
) : LiveFeedSink {
    private val postState = MutableStateFlow(StreamState<LivePost>())
    private val commentState = MutableStateFlow(StreamState<LiveComment>())
    private val decisionState = MutableStateFlow(StreamState<LiveDecision>())
    private val reportState = MutableStateFlow(ReportsState())
    private val counterState = MutableStateFlow<Map<LiveCounter, CounterReading>>(emptyMap())

    val posts: StateFlow<StreamState<LivePost>> = postState.asStateFlow()
    val comments: StateFlow<StreamState<LiveComment>> = commentState.asStateFlow()
    val decisions: StateFlow<StreamState<LiveDecision>> = decisionState.asStateFlow()
    val reports: StateFlow<ReportsState> = reportState.asStateFlow()
    val counters: StateFlow<Map<LiveCounter, CounterReading>> = counterState.asStateFlow()

    override fun posts(batch: LiveBatch<LivePost>) = postState.update { it.with(batch, postCapacity) }

    override fun comments(batch: LiveBatch<LiveComment>) = commentState.update { it.with(batch, commentCapacity) }

    override fun decisions(batch: LiveBatch<LiveDecision>) = decisionState.update { it.with(batch, decisionCapacity) }

    override fun reports(snapshot: LiveReportsSnapshot) {
        reportState.value = ReportsState(snapshot.total, snapshot.items, snapshot.at)
        counter(LiveCounter.PendingReports, CounterReading(snapshot.total, snapshot.at))
    }

    override fun counter(counter: LiveCounter, reading: CounterReading) = counterState.update { it + (counter to reading) }

    fun clearStaffNames() = decisionState.update { state ->
        val cleared = state.items.map { it.withoutModerator() }
        if (cleared == state.items) state else state.copy(items = cleared, revision = state.revision + 1)
    }

    fun clear() {
        postState.value = StreamState()
        commentState.value = StreamState()
        decisionState.value = StreamState()
        reportState.value = ReportsState()
        counterState.value = emptyMap()
    }

    private fun <T : LiveItem> StreamState<T>.with(batch: LiveBatch<T>, capacity: Int): StreamState<T> {
        val known = items.mapTo(HashSet(items.size)) { it.key }
        val added = batch.fresh.filter { known.add(it.key) }
        val replacements = batch.refreshed.associateBy { it.key }
        var replaced = false
        val current = if (replacements.isEmpty()) items else items.map { old ->
            val seen = replacements[old.key]
            if (seen != null && seen != old) {
                replaced = true
                seen
            } else {
                old
            }
        }
        val merged = if (added.isEmpty()) current.take(capacity) else (added + current).sortedByDescending { it.at ?: Instant.DISTANT_PAST }.take(capacity)
        val gapped = batch.gap && !batch.baseline
        return StreamState(
            items = merged,
            updatedAt = batch.at,
            gaps = gaps + if (gapped) 1 else 0,
            missedAtLeast = missedAtLeast + if (gapped) batch.missedAtLeast else 0,
            revision = if (added.isEmpty() && !gapped && !replaced) revision else revision + 1,
        )
    }
}
