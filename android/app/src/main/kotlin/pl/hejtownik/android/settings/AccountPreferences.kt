package pl.hejtownik.android.settings

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import pl.hejtownik.android.feed.ContentPreferences
import pl.hejtownik.android.feed.ContentPreferencesSource
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.model.AccountSettings
import pl.hejtownik.core.repo.AccountSettingsRepository

class AccountPreferences(
    sessionManager: SessionManager,
    private val repository: AccountSettingsRepository,
    scope: CoroutineScope,
    private val readTimeoutMillis: Long = READ_TIMEOUT_MILLIS,
    private val retryDelayMillis: Long = RETRY_DELAY_MILLIS,
) : ContentPreferencesSource {

    private val state = MutableStateFlow(
        if (sessionManager.state.value is SessionState.LoggedIn) ContentPreferences.Loading else ContentPreferences.of(null),
    )
    override val preferences: StateFlow<ContentPreferences> = state.asStateFlow()

    private var generation = 0

    init {
        scope.launch {
            sessionManager.state.map { (it as? SessionState.LoggedIn)?.username }.distinctUntilChanged().collectLatest { username ->
                val mine = ++generation
                if (username == null) {
                    state.value = ContentPreferences.of(null)
                } else {
                    state.value = ContentPreferences.Loading
                    read(mine)
                }
            }
        }
    }

    private suspend fun read(mine: Int) = coroutineScope {
        val request = async { repository.settings() }
        var answer = withTimeoutOrNull(readTimeoutMillis) { request.await() }
        if (answer == null) {

            settle(mine, null)
            answer = request.await()
        }
        if (answer is ApiResult.Err) {
            settle(mine, null)
            delay(retryDelayMillis)
            answer = repository.settings()
        }
        settle(mine, (answer as? ApiResult.Ok)?.value)
    }

    private fun settle(mine: Int, settings: AccountSettings?) {
        if (mine == generation) state.value = ContentPreferences.of(settings)
    }

    fun report(settings: AccountSettings) {
        generation++
        state.value = ContentPreferences.of(settings)
    }

    private companion object {

        const val READ_TIMEOUT_MILLIS = 4_000L

        const val RETRY_DELAY_MILLIS = 30_000L
    }
}
