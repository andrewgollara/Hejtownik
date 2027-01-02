package pl.hejtownik.android.quests.widget

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import pl.hejtownik.core.auth.SessionState

interface QuestWidgetScheduler {
    fun ensureScheduled()

    fun cancel()
}

class QuestWidgetCoordinator(
    private val sessions: Flow<SessionState>,
    private val host: QuestWidgetHost,
    private val store: QuestWidgetStore,
    private val scheduler: QuestWidgetScheduler,
    private val scope: CoroutineScope,
) {
    fun firstWidgetPlaced() {
        scope.launch {
            scheduler.ensureScheduled()
            host.refresh()
        }
    }

    fun lastWidgetRemoved() {
        scope.launch {
            scheduler.cancel()
            store.clearSnapshot()
        }
    }

    fun watch(): Job = scope.launch {
        var previous: String? = null
        sessions.filter { it !is SessionState.Unknown }.map { (it as? SessionState.LoggedIn)?.username }.distinctUntilChanged().collect { user ->
            val switched = previous != null && user != null
            previous = user
            if (!host.placed()) {
                scheduler.cancel()
                store.clearSnapshot()
                return@collect
            }
            if (user == null || switched) {
                scheduler.cancel()
                store.clearSnapshot()
            }
            if (user != null) scheduler.ensureScheduled()
            host.refresh()
        }
    }
}
