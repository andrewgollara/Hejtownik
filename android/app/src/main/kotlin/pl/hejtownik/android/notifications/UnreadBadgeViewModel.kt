package pl.hejtownik.android.notifications

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import pl.hejtownik.android.messages.UnreadMessagesStore
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.repo.UserRepository

class UnreadBadgeViewModel(
    private val users: UserRepository,
    private val sessionManager: SessionManager,
    private val store: UnreadNotificationsStore,
    private val viewer: ViewerStore,
    private val unreadMessages: UnreadMessagesStore = UnreadMessagesStore(),
    private val pollIntervalMillis: Long = POLL_INTERVAL_MILLIS,
) : ViewModel() {



    private val refresher = UnreadCountRefresher(
        users, store, viewer,
        currentUser = { (sessionManager.state.value as? SessionState.LoggedIn)?.username },
        unreadMessages = unreadMessages,
    )

    private var polled = false
    private var polledFor: String? = null

    val count: StateFlow<Int> = store.count

    suspend fun pollWhileActive() {


        sessionManager.state.map { (it as? SessionState.LoggedIn)?.username }.distinctUntilChanged().collectLatest { user ->


            if (!polled || user != polledFor) {
                store.set(0)
                unreadMessages.set(0)
                viewer.set(null)
            }
            polled = true
            polledFor = user
            if (user == null) return@collectLatest
            var failures = 0
            while (true) {
                val answered = refresh()
                failures = if (answered) 0 else failures + 1
                delay(nextDelay(failures))
            }
        }
    }

    internal fun nextDelay(failures: Int): Long =
        if (failures <= 0) pollIntervalMillis else minOf(pollIntervalMillis, RETRY_MILLIS shl (failures - 1).coerceAtMost(10))

    private suspend fun refresh(): Boolean = refresher.refresh()

    companion object {
        const val POLL_INTERVAL_MILLIS = 60_000L

        const val RETRY_MILLIS = 10_000L
    }
}
