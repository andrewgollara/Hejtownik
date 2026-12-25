package pl.hejtownik.android.quests.reminder

import pl.hejtownik.android.messages.PollSession
import pl.hejtownik.android.messages.QuietHours
import pl.hejtownik.android.settings.QuietHoursSetting
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.repo.QuestOffer
import pl.hejtownik.core.repo.QuestPlan
import pl.hejtownik.core.repo.QuestReader
import pl.hejtownik.core.route.RouteBlockedException
import pl.hejtownik.core.route.RoutePolicy
import java.time.ZoneId
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

data class QuestReminderState(
    val account: String? = null,
    val baselined: Boolean = false,
    val offerNotifiedFor: String? = null,
    val endingNotifiedFor: String? = null,
    val day: String? = null,
    val requestsToday: Int = 0,
    val notBefore: Instant? = null,
)

interface QuestReminderStore {
    suspend fun load(): QuestReminderState
    suspend fun save(state: QuestReminderState)
    suspend fun clear()
}

sealed interface QuestReminderNext {
    data class After(val delay: Duration) : QuestReminderNext
    data object Retry : QuestReminderNext
    data object Stop : QuestReminderNext
}

interface QuestNotifier {
    fun offerReady()

    fun endingSoon()

    fun cancelOffer()
    fun cancelEnding()
}

class QuestReminderRunner(
    private val session: PollSession,
    private val quests: QuestReader,
    private val store: QuestReminderStore,
    private val enabled: () -> Boolean,
    private val quietHours: () -> QuietHoursSetting,
    private val notificationsAllowed: () -> Boolean,
    private val isForeground: () -> Boolean,
    private val notifier: QuestNotifier,
    private val clock: Clock = Clock.System,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
    private val route: RoutePolicy = RoutePolicy.Off,
) {
    suspend fun run(attempt: Int): QuestReminderNext {
        if (!enabled()) return QuestReminderNext.Stop
        try {
            route.check()
        } catch (_: RouteBlockedException) {
            return if (attempt < MAX_NETWORK_RETRIES) QuestReminderNext.Retry else QuestReminderNext.After(MIN_GAP)
        }
        val user = session.loggedInUser() ?: return QuestReminderNext.Stop
        val now = clock.now()
        val today = java.time.Instant.ofEpochMilli(now.toEpochMilliseconds()).atZone(zone()).toLocalDate().toString()

        var state = store.load().let { if (it.account == user) it else QuestReminderState(account = user) }
        if (state.day != today) state = state.copy(day = today, requestsToday = 0)

        state.notBefore?.takeIf { it > now }?.let { until ->
            store.save(state)
            return QuestReminderNext.After((until - now).coerceIn(MIN_GAP, MAX_GAP))
        }
        if (state.requestsToday >= MAX_REQUESTS_PER_DAY) {
            store.save(state)
            return QuestReminderNext.After(CAPPED_GAP)
        }
        if (isForeground()) {

            store.save(state)
            return QuestReminderNext.After(MIN_GAP)
        }

        state = state.copy(requestsToday = state.requestsToday + 1)
        store.save(state)
        val items = when (val result = quests.list(page = 1, pageSize = 20, refreshOn401 = false)) {
            is ApiResult.Ok -> result.value.items
            is ApiResult.Err -> return failed(result.error, attempt, state, now)
        }

        val current = QuestPlan.current(items, now)
        val offer = QuestPlan.offer(items, now)
        val newestKey = QuestPlan.newest(items)?.uuid?.ifEmpty { null } ?: NO_QUEST
        val canPost = notificationsAllowed() && !QuietHours.isQuiet(quietHours(), now, zone())

        if (!state.baselined) {

            val endingNow = current?.let { QuestPlan.endingReminderAt(it)?.let { at -> at <= now } } == true
            state = state.copy(
                baselined = true,
                notBefore = null,
                offerNotifiedFor = if (current == null && offer == QuestOffer.Now) newestKey else state.offerNotifiedFor,
                endingNotifiedFor = if (endingNow) current?.uuid else state.endingNotifiedFor,
            )
        } else {
            state = state.copy(notBefore = null)
            if (current == null && offer == QuestOffer.Now && newestKey != state.offerNotifiedFor && canPost) {
                notifier.offerReady()
                state = state.copy(offerNotifiedFor = newestKey)
            }
            if (current != null && current.uuid.isNotEmpty() && current.uuid != state.endingNotifiedFor && canPost) {
                val due = QuestPlan.endingReminderAt(current)
                if (due != null && due <= now && current.progress < current.threshold.coerceAtLeast(1)) {
                    notifier.endingSoon()
                    state = state.copy(endingNotifiedFor = current.uuid)
                }
            }
        }

        if (current != null) notifier.cancelOffer() else notifier.cancelEnding()
        store.save(state)
        return QuestReminderNext.After(nextDelay(current, offer, now))
    }

    private suspend fun failed(error: ApiError, attempt: Int, state: QuestReminderState, now: Instant): QuestReminderNext = when (error) {
        is ApiError.RateLimited -> {
            val wait = (error.retryAfter ?: DEFAULT_RATE_LIMIT_WAIT).coerceIn(MIN_RATE_LIMIT_WAIT, MAX_GAP)
            store.save(state.copy(notBefore = now + wait))
            QuestReminderNext.After(wait.coerceAtLeast(MIN_GAP))
        }

        is ApiError.Network -> if (attempt < MAX_NETWORK_RETRIES) QuestReminderNext.Retry else QuestReminderNext.After(MIN_GAP)
        else -> QuestReminderNext.After(MAX_GAP)
    }

    private fun nextDelay(current: pl.hejtownik.core.model.UserQuest?, offer: QuestOffer, now: Instant): Duration {
        val event = when {
            current != null -> QuestPlan.endingReminderAt(current)?.takeIf { it > now } ?: current.expiredAt?.takeIf { it > now }
            offer is QuestOffer.At -> offer.at
            else -> null
        } ?: return MAX_GAP
        return (event - now + DUE_MARGIN).coerceIn(MIN_GAP, MAX_GAP)
    }

    companion object {
        const val MAX_REQUESTS_PER_DAY = 6
        const val MAX_NETWORK_RETRIES = 1
        const val NO_QUEST = "none"
        val MIN_GAP: Duration = 1.hours
        val MAX_GAP: Duration = 6.hours
        val CAPPED_GAP: Duration = 3.hours
        val DUE_MARGIN: Duration = 2.minutes
        val DEFAULT_RATE_LIMIT_WAIT: Duration = 15.minutes
        val MIN_RATE_LIMIT_WAIT: Duration = 1.minutes
    }
}
