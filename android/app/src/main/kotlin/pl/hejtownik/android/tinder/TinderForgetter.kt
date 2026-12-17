package pl.hejtownik.android.tinder

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState

class TinderForgetter(
    private val sessionManager: SessionManager,
    private val store: TinderStore,
    private val words: WordCacheStore,
    private val scope: CoroutineScope,
) {
    fun start() {
        scope.launch {
            sessionManager.state.collect { session ->
                when (session) {
                    is SessionState.LoggedIn -> {
                        val owner = store.state.value.account
                        if (owner != null && !owner.equals(session.username, ignoreCase = true)) forgetAll()
                    }
                    is SessionState.LoggedOut -> forgetAll()
                    SessionState.Unknown -> Unit
                }
            }
        }
    }

    private suspend fun forgetAll() = withContext(NonCancellable) {
        store.clear()
        words.clear()
    }
}

suspend fun forgetTinderData(store: TinderStore, words: WordCacheStore) = withContext(NonCancellable) {
    store.commit { it.withoutData() }
    words.clear()
}
