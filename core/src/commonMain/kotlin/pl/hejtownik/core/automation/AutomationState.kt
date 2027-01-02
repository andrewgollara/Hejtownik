package pl.hejtownik.core.automation

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import pl.hejtownik.core.model.IsoInstantSerializer
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

@Serializable
data class PendingAction(
    val kind: AutomationKind,
    val target: String?,
    @Serializable(with = IsoInstantSerializer::class) val at: Instant,
    val commentUuid: String? = null,
    val author: String? = null,
)

@Serializable
data class CommentLikeRecord(
    val uuid: String,
    val postSlug: String,
    val author: String,
    @Serializable(with = IsoInstantSerializer::class) val at: Instant,
)

@Serializable
data class DryRunEntry(
    @Serializable(with = IsoInstantSerializer::class) val at: Instant,
    val kind: AutomationKind,
    val postSlug: String,
    val commentUuid: String? = null,
    val author: String? = null,
    val snippet: String = "",
    val questKey: String = "",
)

@Serializable
enum class NoteCode {
    Starting,
    Working,
    Probing,
    DryRun,
    DryRunDone,
    BlocksUnknown,
    QuietHours,
    HourlyCap,
    DailyCap,
    ReadCap,
    Transient,
    RouteBlocked,
    NeedsOthers,
    NotAutomated,
    KindOff,
    NoCandidates,
    NoCommentText,
    NoThreshold,
    QuestComplete,
    NoQuest,
    StartPending,
}

@Serializable
data class AutomationNote(
    val code: NoteCode,
    val task: QuestTask? = null,
    @Serializable(with = IsoInstantSerializer::class) val until: Instant? = null,
)

@Serializable
data class QuestMemory(
    val key: String,
    val baseline: Int,
    val given: Int = 0,
    val lastProgress: Int,
    val stalled: Int = 0,
    val proved: Boolean = false,
    val probes: Int = 0,
    val skips: Int = 0,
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
    val commentLikes: List<CommentLikeRecord> = emptyList(),
    val reads: List<@Serializable(with = IsoInstantSerializer::class) Instant> = emptyList(),
    val dryLog: List<DryRunEntry> = emptyList(),
    val note: AutomationNote? = null,
    val pending: PendingAction? = null,
    val transientFailures: Int = 0,
    val refusals: Int = 0,
    @Serializable(with = IsoInstantSerializer::class) val startRetryAt: Instant? = null,
    val damaged: Boolean = false,
) {
    fun counters(now: Instant): AutomationCounters =
        AutomationCounters(lastHour = actions.count { it > now - 1.hours }, lastDay = actions.count { it > now - 24.hours })

    internal fun pruned(now: Instant): AutomationState {
        val week = now - 7.days
        val pruned = prunedDay(now)
        val likes = pruned.commentLikes.filter { it.at > week }
        val rehearsed = pruned.dryLog.filter { it.at > week }
        return if (likes.size == pruned.commentLikes.size && rehearsed.size == pruned.dryLog.size) pruned else pruned.copy(commentLikes = likes, dryLog = rehearsed)
    }

    private fun prunedDay(now: Instant): AutomationState {
        val day = now - 24.hours
        val keptActions = actions.filter { it > day }
        val keptRuns = workRuns.filter { it > day }
        val keptReads = reads.filter { it > now - 1.hours }
        return if (keptActions.size == actions.size && keptRuns.size == workRuns.size && keptReads.size == reads.size) this else copy(actions = keptActions, workRuns = keptRuns, reads = keptReads)
    }

    internal fun remembering(slug: String): AutomationState {
        val kept = slug.stored(StoredFields.SLUG)
        return copy(recentSlugs = (recentSlugs.filter { it != kept } + kept).takeLast(QuestAutomationLimits.RECENT_SLUGS))
    }

    internal fun rememberingComment(record: CommentLikeRecord): AutomationState {
        val kept = record.copy(uuid = record.uuid.stored(StoredFields.UUID), postSlug = record.postSlug.stored(StoredFields.SLUG), author = record.author.stored(StoredFields.AUTHOR))
        return copy(commentLikes = (commentLikes.filter { it.uuid != kept.uuid } + kept).takeLast(QuestAutomationLimits.RECENT_SLUGS))
    }

    internal fun rehearsing(entry: DryRunEntry): AutomationState {
        val kept = entry.copy(
            postSlug = entry.postSlug.stored(StoredFields.SLUG),
            commentUuid = entry.commentUuid?.stored(StoredFields.UUID),
            author = entry.author?.stored(StoredFields.AUTHOR),
            snippet = entry.snippet.stored(StoredFields.SNIPPET),
            questKey = entry.questKey.stored(StoredFields.UUID),
        )
        return copy(dryLog = (dryLog + kept).takeLast(DRY_LOG_SIZE))
    }

    internal fun waitForRoom(now: Instant, window: Duration, limit: Int): Duration = waitForRoom(actions, now, window, limit)

    internal fun waitForRoom(moments: List<Instant>, now: Instant, window: Duration, limit: Int): Duration {
        val inside = moments.filter { it > now - window }.sorted()
        if (inside.size < limit) return Duration.ZERO

        val blocker = inside[inside.size - limit]
        return (blocker + window - now).coerceAtLeast(Duration.ZERO)
    }
}

private const val DRY_LOG_SIZE = 50

internal object StoredFields {
    const val UUID = 64
    const val SLUG = 160
    const val AUTHOR = 48
    const val SNIPPET = 60
}

internal fun String.stored(max: Int): String = if (length <= max) this else take(max).let { if (it.last().isHighSurrogate()) it.dropLast(1) else it }

private fun <T> List<T>.dropOldestQuarter(): List<T> = if (isEmpty()) this else drop(maxOf(1, size / 4))

interface QuestAutomationStore {
    suspend fun load(): AutomationState
    suspend fun save(state: AutomationState)
}

object AutomationStateCodec {
    internal const val MAX_TEXT = 64 * 1024
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun encode(state: AutomationState): String {
        var current = state
        var text = json.encodeToString(AutomationState.serializer(), current)
        while (text.length > MAX_TEXT) {
            if (current.dryLog.isEmpty() && current.commentLikes.isEmpty() && current.recentSlugs.isEmpty()) return text
            current = current.copy(
                dryLog = current.dryLog.dropOldestQuarter(),
                commentLikes = current.commentLikes.dropOldestQuarter(),
                recentSlugs = current.recentSlugs.dropOldestQuarter(),
            )
            text = json.encodeToString(AutomationState.serializer(), current)
        }
        return text
    }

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
