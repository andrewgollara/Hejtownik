package pl.hejtownik.android.stats

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.stats.HejtoStatsRepository

class HejtoStatsGate(
    private val store: StatsPairingStore,
    private val sessionManager: SessionManager,
    private val repository: HejtoStatsRepository,
    private val figures: MyMonthFigures,
    private val scope: CoroutineScope,
) {
    val enabled: StateFlow<Boolean> = combine(store.state, sessionManager.state) { state, session ->
        val user = (session as? SessionState.LoggedIn)?.username
        val owner = state.account
        state.consentVersion == StatsConsent.CURRENT_VERSION && owner != null && user != null && owner.equals(user, ignoreCase = true)
    }.distinctUntilChanged().stateIn(scope, SharingStarted.Eagerly, false)

    val needsConsent: Boolean get() = store.state.value.consentVersion != StatsConsent.CURRENT_VERSION

    fun start() {
        scope.launch {
            sessionManager.state.collect { session ->
                when (session) {
                    is SessionState.LoggedIn -> {
                        val owner = store.state.value.account
                        if (owner != null && !owner.equals(session.username, ignoreCase = true)) disable()
                    }
                    is SessionState.LoggedOut -> disable()
                    SessionState.Unknown -> Unit
                }
            }
        }
    }

    suspend fun enable() {
        val user = (sessionManager.state.value as? SessionState.LoggedIn)?.username ?: return
        store.commit { StatsPairingState(account = user, consentVersion = StatsConsent.CURRENT_VERSION) }
    }

    suspend fun disable() = withContext(NonCancellable) {
        store.commit { StatsPairingState() }
        repository.clearCache()
        figures.clear()
    }
}
