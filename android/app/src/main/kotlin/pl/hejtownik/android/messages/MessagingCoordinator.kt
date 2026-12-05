package pl.hejtownik.android.messages

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.hejtownik.android.messages.notify.ShortcutCleanup
import pl.hejtownik.android.messages.notify.ShortcutStore
import pl.hejtownik.android.settings.MessageTextMode
import pl.hejtownik.android.settings.MessagingSettings
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.model.MessagingAccess

interface WorkScheduler {

    fun schedule(intervalMinutes: Int)
    fun cancel()
}

fun interface NotificationCanceller {
    fun cancelNotifications()
}

interface MessagingCleanup {

    fun cancelNotifications()

    fun removeShortcutsAndDrafts()
}

class DefaultMessagingCleanup(
    private val notifications: NotificationCanceller,
    private val shortcuts: ShortcutStore,
    private val drafts: DraftStore,

    private val editorDrafts: pl.hejtownik.android.editor.DraftPersistence? = null,
) : MessagingCleanup {
    override fun cancelNotifications() = notifications.cancelNotifications()

    override fun removeShortcutsAndDrafts() {
        ShortcutCleanup.run(shortcuts)
        drafts.clear()
        editorDrafts?.clearAll()
    }
}

fun interface NotificationPermission {
    fun allowed(): Boolean
}

sealed interface MessagingPlan {
    data object Idle : MessagingPlan
    data class Poll(val minutes: Int) : MessagingPlan
}

fun planFor(session: SessionState, settings: MessagingSettings, state: MessagingState, notificationsAllowed: Boolean): MessagingPlan {
    val login = session as? SessionState.LoggedIn ?: return MessagingPlan.Idle
    if (!notificationsAllowed || !MessagingState.sameAccount(state.account, login.username)) return MessagingPlan.Idle

    val messagesWanted = settings.messagingEnabledByUser && state.access == MessagingAccess.Verified
    if (!messagesWanted && !settings.repliesEnabled) return MessagingPlan.Idle
    return MessagingPlan.Poll(settings.pollInterval.minutes)
}

class MessagingCoordinator(
    private val sessions: Flow<SessionState>,
    private val settings: Flow<MessagingSettings>,
    private val store: MessagingStateStore,
    private val scheduler: WorkScheduler,
    private val cleanup: MessagingCleanup,
    private val permission: NotificationPermission,
    private val scope: CoroutineScope,

    private val clearConsent: () -> Unit = {},
) {
    private val recheckTick = MutableStateFlow(0)

    fun recheck() = recheckTick.update { it + 1 }

    suspend fun beforeLogout() {
        store.commit { MessagingState() }
        clearConsent()
        scheduler.cancel()
        cleanup.cancelNotifications()
        cleanup.removeShortcutsAndDrafts()
    }

    fun start(): Job = scope.launch {
        var lastPlan: MessagingPlan? = null
        var lastMode: MessageTextMode? = null
        var wasLoggedOut = false
        combine(sessions, settings, store.state, recheckTick) { session, wanted, state, _ -> Snapshot(session, wanted, state) }.collect { (session, wanted, state) ->
            when (session) {
                is SessionState.LoggedOut -> {

                    if (!wasLoggedOut) {
                        scheduler.cancel()
                        cleanup.cancelNotifications()
                        cleanup.removeShortcutsAndDrafts()
                    }
                    wasLoggedOut = true
                    if (state != MessagingState()) store.update { MessagingState() }
                    lastPlan = MessagingPlan.Idle
                    lastMode = null
                    return@collect
                }
                is SessionState.LoggedIn -> {
                    wasLoggedOut = false
                    if (state.account == null) {
                        store.update { it.forAccount(session.username) }
                        return@collect
                    }
                    if (!MessagingState.sameAccount(state.account, session.username)) {

                        store.update { MessagingState(account = session.username) }
                        clearConsent()
                        scheduler.cancel()
                        cleanup.cancelNotifications()
                        cleanup.removeShortcutsAndDrafts()
                        lastPlan = MessagingPlan.Idle
                        return@collect
                    }
                }
                SessionState.Unknown -> {
                    wasLoggedOut = false
                    return@collect
                }
            }
            if (lastMode != null && lastMode != wanted.textMode) cleanup.cancelNotifications()
            lastMode = wanted.textMode

            val plan = planFor(session, wanted, state, permission.allowed())
            if (plan == lastPlan) return@collect
            val before = lastPlan
            lastPlan = plan
            when (plan) {
                is MessagingPlan.Poll -> scheduler.schedule(plan.minutes)
                MessagingPlan.Idle -> {
                    scheduler.cancel()
                    if (before is MessagingPlan.Poll) store.update { it.copy(baselined = false, repliesWatermark = null) }
                }
            }
        }
    }

    private data class Snapshot(val session: SessionState, val settings: MessagingSettings, val state: MessagingState)
}
