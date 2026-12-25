package pl.hejtownik.core.automation

import pl.hejtownik.core.model.UserQuest
import kotlin.random.Random
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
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
}

enum class AutomationKind { Piorun, Start, Comment }

data class AutomationSettings(
    val enabled: Boolean = false,
    val piorun: Boolean = false,
    val start: Boolean = false,
    val comment: Boolean = false,
    val comments: List<String> = emptyList(),
)

enum class StopReason(val locks: Boolean) {
    SignedOut(true),
    Forbidden(true),
    TooManyRequests(true),
    Challenge(true),
    BanHint(true),
    NoProgress(true),
    Refused(true),

    StateLost(true),
    Manual(false),
}

enum class IdleReason {
    NoQuest,
    QuestComplete,
    NoThreshold,
    NotAutomated,
    KindOff,
    NoCandidates,
    NoCommentText,

    StartPending,
}

enum class WaitReason { Gap, HourlyCap, DailyCap, RouteBlocked, Transient, Budget }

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
    WriteComments,
    Other,
    ;

    companion object {
        private val giveWords = listOf("rozdaj", "zapiorunuj")
        private val receiveWords = listOf("zdob", "otrzymaj", "zbierz")
        private val writeWords = listOf("komentuj", "napisz", "dodaj", "dodawaj")

        fun of(quest: UserQuest): QuestTask {
            val text = (quest.name + " " + quest.description).lowercase()
            if (receiveWords.any { it in text }) return Other
            val mentionsComments = "komentarz" in text
            if (giveWords.any { it in text }) return if (mentionsComments) Other else GivePioruny
            if ("komentuj" in text) return WriteComments
            if (mentionsComments && writeWords.any { it in text }) return WriteComments
            return Other
        }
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
