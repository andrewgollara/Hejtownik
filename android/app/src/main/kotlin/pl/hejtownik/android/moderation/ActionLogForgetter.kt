package pl.hejtownik.android.moderation

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.moderation.ActionLog

class ActionLogForgetter(
    private val sessionManager: SessionManager,
    private val log: ActionLog,
    private val scope: CoroutineScope,
) {
    fun start() {
        scope.launch {
            var owner: String? = null
            sessionManager.state.collect { session ->
                when (session) {
                    is SessionState.LoggedIn -> {
                        if (owner != null && !owner.equals(session.username, ignoreCase = true)) log.clear()
                        owner = session.username
                    }
                    is SessionState.LoggedOut -> {
                        log.clear()
                        owner = null
                    }
                    SessionState.Unknown -> Unit
                }
            }
        }
        scope.launch { log.refresh() }
    }
}
