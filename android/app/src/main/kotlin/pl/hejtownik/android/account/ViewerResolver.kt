package pl.hejtownik.android.account

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.repo.UserRepository

class ViewerResolver(
    private val users: UserRepository,
    private val sessionManager: SessionManager,
    private val viewer: ViewerStore,
) {
    private val lock = Mutex()

    suspend fun ensureName(): String? {
        viewer.username.value?.let { return it }
        if (sessionManager.state.value !is SessionState.LoggedIn) return null
        return lock.withLock {
            viewer.username.value?.let { return@withLock it }
            when (val me = users.me()) {
                is ApiResult.Ok -> {

                    if (sessionManager.state.value !is SessionState.LoggedIn) return@withLock null
                    me.value.username.trim().takeIf { it.isNotEmpty() }?.also { viewer.set(it) }
                }
                is ApiResult.Err -> null
            }
        }
    }
}
