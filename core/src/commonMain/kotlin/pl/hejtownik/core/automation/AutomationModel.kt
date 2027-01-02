package pl.hejtownik.core.automation

import pl.hejtownik.core.model.UserQuest
import kotlin.random.Random
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

object QuestAutomationLimits {
    val MIN_GAP: Duration = 20.seconds
    val MAX_GAP: Duration = 90.seconds

    const val MAX_PER_HOUR = 12
    const val MAX_PER_DAY = 40

    const val MAX_WORK_RUNS_PER_DAY = 4

    val STOP_DURATION: Duration = 24.hours

    val WORK_RUN_BUDGET: Duration = 8.minutes

    const val STALL_LIMIT = 3

    const val REFUSAL_LIMIT = 2

    const val TRANSIENT_LIMIT = 3

    val IDLE_RECHECK: Duration = 15.minutes
    val NO_CANDIDATES_RECHECK: Duration = 10.minutes
    val START_RETRY: Duration = 30.minutes
    val TRANSIENT_WAIT: Duration = 5.minutes
    val LONG_PAUSE: Duration = 30.minutes
    val ROUTE_RECHECK: Duration = 30.seconds

    const val MAX_COMMENT_LENGTH = 300
    const val MAX_COMMENTS = 30

    const val RECENT_SLUGS = 200

    const val PROBE_ACTIONS = 2

    const val MAX_READS_PER_HOUR = 30

    val QUEUE_TTL: Duration = 10.minutes

    const val MAX_COMMENT_LIKES_PER_POST = 2
    const val MAX_COMMENT_LIKES_PER_AUTHOR_PER_DAY = 2

    const val DRY_RUN_LIMIT = 10

    const val GONE_STREAK_LIMIT = 3

    const val TRANSIENT_STOP_LIMIT = 6

    val ROUTE_STOP_AFTER: Duration = 1.hours
}

enum class AutomationKind { Piorun, Start, Comment, CommentLike }

data class AutomationSettings(
    val enabled: Boolean = false,
    val piorun: Boolean = false,
    val start: Boolean = false,
    val comment: Boolean = false,
    val comments: List<String> = emptyList(),
    val dryRun: Boolean = false,
    val quietHours: QuietHours = QuietHours.DEFAULT,
)

data class QuietHours(val startHour: Int, val endHour: Int) {
    fun contains(hour: Int): Boolean = when {
        startHour == endHour -> false
        startHour < endHour -> hour in startHour until endHour
        else -> hour >= startHour || hour < endHour
    }

    fun remaining(msOfDay: Long): Duration {
        if (!contains((msOfDay / HOUR_MS).toInt())) return Duration.ZERO
        val endMs = endHour * HOUR_MS
        return ((endMs - msOfDay + DAY_MS) % DAY_MS).milliseconds
    }

    companion object {
        val DEFAULT = QuietHours(0, 7)
        val OFF = QuietHours(0, 0)
        private const val HOUR_MS = 3_600_000L
        private const val DAY_MS = 86_400_000L
    }
}

enum class StopReason(val locks: Boolean) {
    SignedOut(true),
    Forbidden(true),
    TooManyRequests(true),
    Challenge(true),
    BanHint(true),
    NoProgress(true),
    Refused(true),

    ServerErrors(false),

    RouteClosed(false),

    StateLost(true),
    Manual(false),
}

enum class IdleReason {
    NoQuest,
    QuestComplete,
    NoThreshold,
    NotAutomated,

    NeedsOthers,

    DryRunDone,

    BlocksUnknown,
    KindOff,
    NoCandidates,
    NoCommentText,

    StartPending,
}

enum class WaitReason { Gap, HourlyCap, DailyCap, RouteBlocked, Transient, Budget, QuietHours, ReadCap }

sealed interface AutomationStep {
    data class Acted(val kind: AutomationKind, val nextIn: Duration) : AutomationStep

    data class Idle(val why: IdleReason, val recheckIn: Duration) : AutomationStep

    data class Waiting(val why: WaitReason, val retryIn: Duration) : AutomationStep

    data class Stopped(val reason: StopReason, val until: kotlin.time.Instant?) : AutomationStep

    data object Off : AutomationStep

    data object Busy : AutomationStep

    data object Inactive : AutomationStep
}

enum class QuestTask {
    GivePioruny,
    GivePiorunyToComments,
    WriteComments,
    Other,
    ;

    companion object {
        fun of(quest: UserQuest): QuestTask = QuestWordings.read(quest).task
    }
}

enum class QuestAxis { Give, Earn, Write, Unknown }

enum class QuestTarget { Posts, Comments, Mixed, Unspecified }

data class QuestWording(val axis: QuestAxis, val target: QuestTarget) {
    val task: QuestTask
        get() = when (axis) {
            QuestAxis.Give -> when (target) {
                QuestTarget.Comments -> QuestTask.GivePiorunyToComments
                QuestTarget.Mixed -> QuestTask.Other
                QuestTarget.Posts, QuestTarget.Unspecified -> QuestTask.GivePioruny
            }
            QuestAxis.Write -> QuestTask.WriteComments
            QuestAxis.Earn, QuestAxis.Unknown -> QuestTask.Other
        }
}

object QuestWordings {
    private class AxisRule(val axis: QuestAxis, val anyOf: List<String>, val alsoNeeds: String? = null)

    private val axisRules = listOf(
        AxisRule(QuestAxis.Earn, listOf("zdob", "otrzymaj", "zbierz")),
        AxisRule(QuestAxis.Give, listOf("rozdaj", "zapiorunuj")),
        AxisRule(QuestAxis.Write, listOf("komentuj")),
        AxisRule(QuestAxis.Write, listOf("napisz", "dodaj", "dodawaj"), alsoNeeds = "komentarz"),
    )
    private val commentWords = listOf("komentarz")
    private val postWords = listOf("wpis")

    fun read(quest: UserQuest): QuestWording {
        val text = (quest.name + " " + quest.description).lowercase()
        val axis = axisRules.firstOrNull { rule -> rule.anyOf.any { it in text } && (rule.alsoNeeds == null || rule.alsoNeeds in text) }?.axis ?: QuestAxis.Unknown
        val comments = commentWords.any { it in text }
        val posts = postWords.any { it in text }
        val target = when {
            comments && posts -> QuestTarget.Mixed
            comments -> QuestTarget.Comments
            posts -> QuestTarget.Posts
            else -> QuestTarget.Unspecified
        }
        return QuestWording(axis, target)
    }
}

object AutomationComments {
    fun parse(raw: String): List<String> = raw.split('\n').mapNotNull(::clean).distinct().take(QuestAutomationLimits.MAX_COMMENTS)

    fun toText(list: List<String>): String = list.joinToString("\n")

    private fun clean(line: String): String? {
        val sb = StringBuilder(line.length)
        for (c in line) {
            when {
                c.isISOControl() || c.isWhitespace() -> sb.append(' ')
                c.category == CharCategory.FORMAT -> Unit
                else -> sb.append(c)
            }
        }
        val text = sb.toString().split(' ').filter { it.isNotEmpty() }.joinToString(" ")
        if (text.isEmpty()) return null
        return text.take(QuestAutomationLimits.MAX_COMMENT_LENGTH).let { if (it.lastOrNull()?.isHighSurrogate() == true) it.dropLast(1) else it }.trimEnd()
    }

    fun pick(list: List<String>, last: String?, random: Random): String? {
        val options = list.filter { it != last }
        if (options.isEmpty()) return null
        return options[random.nextInt(options.size)]
    }
}
