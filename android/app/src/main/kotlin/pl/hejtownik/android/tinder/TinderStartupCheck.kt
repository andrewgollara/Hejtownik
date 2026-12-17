package pl.hejtownik.android.tinder

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState

class TinderStartupCheck(
    private val store: TinderStore,
    private val words: WordCacheStore,
    private val sessionManager: SessionManager,
    private val scope: CoroutineScope,
) {
    fun start() {
        scope.launch {
            val session = sessionManager.state.first { it !is SessionState.Unknown }
            run((session as? SessionState.LoggedIn)?.username)
        }
    }

    suspend fun run(loggedInAs: String?) {
        val state = store.state.value
        val mine = loggedInAs != null && state.account.equals(loggedInAs, ignoreCase = true)
        if (state.active && mine) return
        if (state.hasData) store.commit { it.withoutData() }
        if (!words.isEmpty()) words.clear()
    }
}
