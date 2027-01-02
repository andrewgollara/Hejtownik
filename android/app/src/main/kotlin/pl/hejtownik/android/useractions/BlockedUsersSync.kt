package pl.hejtownik.android.useractions

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.repo.UserRepository

fun SessionManager.loggedInNames(): Flow<String?> = state.map { (it as? SessionState.LoggedIn)?.username }.distinctUntilChanged()

class BlockedUsersSync(
    private val store: BlockedUsersStore,
    private val names: Flow<String?>,
    private val users: UserRepository,
    private val scope: CoroutineScope,
) {
    fun start(): Job = scope.launch {
        names.collectLatest { name ->
            store.clear()
            if (name != null) hydrate(name)
        }
    }

    private suspend fun hydrate(viewer: String) {
        val generation = store.generation
        var page = 1
        while (page <= MAX_PAGES) {
            val result = users.blockedUsers(page = page, pageSize = PAGE_SIZE)
            if (result !is ApiResult.Ok) return
            for (entry in result.value.items) {
                val user = entry.username
                if (user.equals(viewer, ignoreCase = true)) continue
                store.setIfCurrent(generation, user, true)
            }
            if (!result.value.hasNext) {
                store.markFullyLoadedIfCurrent(generation)
                return
            }
            page++
        }
    }

    private companion object {
        const val PAGE_SIZE = 50

        const val MAX_PAGES = 100
    }
}
