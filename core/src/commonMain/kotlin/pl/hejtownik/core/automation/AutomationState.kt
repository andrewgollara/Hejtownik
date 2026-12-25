package pl.hejtownik.core.automation

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import pl.hejtownik.core.model.IsoInstantSerializer
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

@Serializable
data class PendingAction(
    val kind: AutomationKind,
    val target: String?,
    @Serializable(with = IsoInstantSerializer::class) val at: Instant,
)

@Serializable
data class QuestMemory(
    val key: String,
    val baseline: Int,
    val given: Int = 0,
    val lastProgress: Int,
    val stalled: Int = 0,
)

@Serializable
data class StopRecord(
    val reason: StopReason,
    @Serializable(with = IsoInstantSerializer::class) val at: Instant,
)

data class AutomationCounters(val lastHour: Int, val lastDay: Int)

@Serializable
data class AutomationState(
    val account: String? = null,
    @Serializable(with = IsoInstantSerializer::class) val stoppedUntil: Instant? = null,
    val lastStop: StopRecord? = null,
    val actions: List<@Serializable(with = IsoInstantSerializer::class) Instant> = emptyList(),
    val workRuns: List<@Serializable(with = IsoInstantSerializer::class) Instant> = emptyList(),
    @Serializable(with = IsoInstantSerializer::class) val nextActionAt: Instant? = null,
    val quest: QuestMemory? = null,
    val recentSlugs: List<String> = emptyList(),
    val lastComment: String? = null,
    val pending: PendingAction? = null,
    val transientFailures: Int = 0,
    val refusals: Int = 0,
    @Serializable(with = IsoInstantSerializer::class) val startRetryAt: Instant? = null,
    val damaged: Boolean = false,
) {
    fun counters(now: Instant): AutomationCounters =
        AutomationCounters(lastHour = actions.count { it > now - 1.hours }, lastDay = actions.count { it > now - 24.hours })

    internal fun pruned(now: Instant): AutomationState {
        val day = now - 24.hours
        val keptActions = actions.filter { it > day }
        val keptRuns = workRuns.filter { it > day }
        return if (keptActions.size == actions.size && keptRuns.size == workRuns.size) this else copy(actions = keptActions, workRuns = keptRuns)
    }

    internal fun remembering(slug: String): AutomationState =
        copy(recentSlugs = (recentSlugs.filter { it != slug } + slug).takeLast(QuestAutomationLimits.RECENT_SLUGS))

    internal fun waitForRoom(now: Instant, window: Duration, limit: Int): Duration {
        val inside = actions.filter { it > now - window }.sorted()
        if (inside.size < limit) return Duration.ZERO

        val blocker = inside[inside.size - limit]
        return (blocker + window - now).coerceAtLeast(Duration.ZERO)
    }
}

interface QuestAutomationStore {
    suspend fun load(): AutomationState
    suspend fun save(state: AutomationState)
}

object AutomationStateCodec {
    private const val MAX_TEXT = 64 * 1024
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun encode(state: AutomationState): String = json.encodeToString(AutomationState.serializer(), state)

    fun decode(text: String?): AutomationState {
        if (text == null) return AutomationState()
        if (text.length > MAX_TEXT) return AutomationState(damaged = true)
        return try {
            json.decodeFromString(AutomationState.serializer(), text)
        } catch (_: Exception) {
            AutomationState(damaged = true)
        }
    }
}
