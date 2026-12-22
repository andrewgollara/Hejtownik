package pl.hejtownik.android.quests.reminder

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import pl.hejtownik.android.messages.NotificationPermission
import pl.hejtownik.core.auth.SessionState
import kotlin.time.Duration

interface QuestReminderScheduler {
    fun ensureScheduled(delay: Duration)

    fun scheduleNext(delay: Duration)

    fun cancel()
}

class QuestReminderCoordinator(
    private val sessions: Flow<SessionState>,
    private val wanted: Flow<Boolean>,
    private val store: QuestReminderStore,
    private val scheduler: QuestReminderScheduler,
    private val notifier: QuestNotifier,
    private val permission: NotificationPermission,
    private val scope: CoroutineScope,
) {
    private val recheckTick = MutableStateFlow(0)

    fun recheck() {
        recheckTick.value = recheckTick.value + 1
    }

    fun start(): Job = scope.launch {
        var lastPlan: Boolean? = null
        combine(sessions.filter { it !is SessionState.Unknown }, wanted, recheckTick) { session, on, _ -> session is SessionState.LoggedIn && on && permission.allowed() }.collect { plan ->

            if (plan == lastPlan) return@collect
            lastPlan = plan
            if (plan) {
                scheduler.ensureScheduled(FIRST_RUN_DELAY)
            } else {
                scheduler.cancel()
                notifier.cancelOffer()
                notifier.cancelEnding()
                store.clear()
            }
        }
    }

    companion object {
        val FIRST_RUN_DELAY: Duration = Duration.parse("PT15M")
    }
}
