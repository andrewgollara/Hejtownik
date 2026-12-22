package pl.hejtownik.core.repo

import pl.hejtownik.core.auth.LoginError
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.model.QuestStatus
import pl.hejtownik.core.model.UserQuest
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

sealed interface QuestOffer {
    data object Running : QuestOffer

    data object Now : QuestOffer

    data class At(val at: Instant) : QuestOffer
}

object QuestPlan {
    private val OFFER_GAP = 6.hours

    val ENDING_REMINDER_LEAD: Duration = 3.hours

    private fun UserQuest.isRunning(now: Instant): Boolean =
        status == QuestStatus.Active && (expiredAt?.let { it > now } ?: true)

    fun current(quests: List<UserQuest>, now: Instant): UserQuest? = quests.firstOrNull { it.isRunning(now) }

    fun timeLeft(quest: UserQuest, now: Instant): Duration? = quest.expiredAt?.let { (it - now).coerceAtLeast(Duration.ZERO) }

    fun progressFraction(quest: UserQuest): Float {
        if (quest.threshold <= 0) return 0f
        return (quest.progress.toFloat() / quest.threshold.toFloat()).coerceIn(0f, 1f)
    }

    fun newest(quests: List<UserQuest>): UserQuest? = quests.maxWithOrNull(compareBy { it.createdAt ?: Instant.DISTANT_PAST })

    fun offer(quests: List<UserQuest>, now: Instant): QuestOffer {
        val newest = newest(quests) ?: return QuestOffer.Now
        if (newest.isRunning(now)) return QuestOffer.Running
        if (newest.status == QuestStatus.Expired) return QuestOffer.Now
        val expired = newest.expiredAt?.let { it <= now } ?: false
        if (expired && newest.status != QuestStatus.Completed) return QuestOffer.Now
        val created = newest.createdAt ?: return QuestOffer.Now
        val at = created + OFFER_GAP
        return if (now >= at) QuestOffer.Now else QuestOffer.At(at)
    }

    fun endingReminderAt(quest: UserQuest): Instant? = quest.expiredAt?.minus(ENDING_REMINDER_LEAD)

    fun offerReminderAt(offer: QuestOffer, now: Instant): Instant? = (offer as? QuestOffer.At)?.at?.takeIf { it > now }
}

sealed interface QuestProblem {
    data object SignedOut : QuestProblem

    data object NotAllowed : QuestProblem

    data object NotAvailable : QuestProblem

    data class NotNow(val detail: String?) : QuestProblem

    data class TooManyRequests(val retryAfter: Duration?) : QuestProblem

    data class Refused(val detail: String) : QuestProblem

    data object Server : QuestProblem

    data object Offline : QuestProblem

    data object Unexpected : QuestProblem
}

private const val MAX_DETAIL = 200

fun ApiError.toQuestProblem(): QuestProblem = when (this) {
    ApiError.Unauthorized -> QuestProblem.SignedOut
    is ApiError.LoginFailed -> if (kind is LoginError.Network) QuestProblem.Offline else QuestProblem.SignedOut
    ApiError.Forbidden, ApiError.Locked -> QuestProblem.NotAllowed
    ApiError.NotFound -> QuestProblem.NotAvailable
    ApiError.Conflict -> QuestProblem.NotNow(null)
    is ApiError.RateLimited -> QuestProblem.TooManyRequests(retryAfter)
    is ApiError.Validation -> QuestProblem.Refused(detail.map { if (it.isISOControl()) ' ' else it }.joinToString("").trim().take(MAX_DETAIL))
    is ApiError.Server -> QuestProblem.Server
    is ApiError.Network -> QuestProblem.Offline
    ApiError.Challenge, is ApiError.Decoding -> QuestProblem.Unexpected
}
