package pl.hejtownik.android.trends

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import pl.hejtownik.android.commandcenter.RequestUsageMemory
import pl.hejtownik.android.settings.LocalSettingsStore
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState

class HistoryForgetter(
    private val sessionManager: SessionManager,
    private val vault: SecretHistoryVault,
    private val settings: LocalSettingsStore,
    private val scope: CoroutineScope,
    private val usage: RequestUsageMemory? = null,
) {
    private suspend fun forget() {
        usage?.reset()
        vault.endAccount()
        settings.update { it.copy(commandCenter = it.commandCenter.copy(staffBreakdown = false)) }
    }

    fun start() {
        scope.launch {
            var owner: String? = null
            sessionManager.state.collect { session ->
                when (session) {
                    is SessionState.LoggedIn -> {
                        if (owner != null && !owner.equals(session.username, ignoreCase = true)) forget()
                        owner = session.username
                    }
                    is SessionState.LoggedOut -> {
                        forget()
                        owner = null
                    }
                    SessionState.Unknown -> Unit
                }
            }
        }
    }
}
