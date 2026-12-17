package pl.hejtownik.android.tinder

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.hejtownik.android.settings.LocalSettingsStore
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState

class TinderGate(
    private val store: TinderStore,
    private val words: WordCacheStore,
    private val sessionManager: SessionManager,
    private val settings: LocalSettingsStore,
    scope: CoroutineScope,
) {
    val enabled: StateFlow<Boolean> = combine(store.state, sessionManager.state) { state, session ->
        val user = (session as? SessionState.LoggedIn)?.username
        state.active && user != null && state.account.equals(user, ignoreCase = true)
    }.distinctUntilChanged().stateIn(scope, SharingStarted.Eagerly, false)

    private val mirrorScope = scope

    val needsConsent: Boolean get() = store.state.value.consentVersion != TinderConsent.CURRENT_VERSION

    fun start() {
        mirrorScope.launch {
            enabled.collect { on -> settings.update { if (it.hejtoTinder == on) it else it.copy(hejtoTinder = on) } }
        }
    }

    suspend fun enable() {
        val user = (sessionManager.state.value as? SessionState.LoggedIn)?.username ?: return
        store.commit { it.forAccount(user).copy(enabled = true, consentVersion = TinderConsent.CURRENT_VERSION) }
    }

    suspend fun deleteData() = withContext(NonCancellable) {
        store.commit { it.withoutData() }
        words.clear()
    }

    suspend fun disable() = withContext(NonCancellable) {
        store.commit { it.withoutData().copy(enabled = false, consentVersion = 0) }
        words.clear()
    }
}
