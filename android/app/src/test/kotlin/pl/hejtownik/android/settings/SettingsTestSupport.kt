package pl.hejtownik.android.settings

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.model.AccountSettings
import pl.hejtownik.core.repo.AccountSettingsChange
import pl.hejtownik.core.repo.AccountSettingsRepository

internal class InMemoryLocalSettings(initial: LocalSettings = LocalSettings()) : LocalSettingsStore {
    private val state = MutableStateFlow(initial)
    override val settings: StateFlow<LocalSettings> = state.asStateFlow()
    override fun update(transform: (LocalSettings) -> LocalSettings) = state.update(transform)
}

internal class FakeAccountSettingsRepository : AccountSettingsRepository {
    var settingsResult: ApiResult<AccountSettings> = ApiResult.Ok(AccountSettings())
    var updateResult: ApiResult<Unit> = ApiResult.Ok(Unit)
    var settingsGate: CompletableDeferred<Unit>? = null
    var updateGate: CompletableDeferred<Unit>? = null
    var reads = 0
    val updates = mutableListOf<AccountSettingsChange>()

    override suspend fun settings(): ApiResult<AccountSettings> {
        reads++
        val answer = settingsResult
        settingsGate?.await()
        return answer
    }

    override suspend fun update(change: AccountSettingsChange): ApiResult<Unit> {
        updates += change
        updateGate?.await()
        return updateResult
    }
}
