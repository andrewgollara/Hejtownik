package pl.hejtownik.android.stats

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

object StatsConsent {
    const val CURRENT_VERSION = 1
}

data class StatsPairingState(val account: String? = null, val consentVersion: Int = 0)

interface StatsPairingStore {
    val state: StateFlow<StatsPairingState>
    suspend fun commit(transform: (StatsPairingState) -> StatsPairingState)
}

class MemoryStatsPairingStore(initial: StatsPairingState = StatsPairingState()) : StatsPairingStore {
    private val flow = MutableStateFlow(initial)
    override val state: StateFlow<StatsPairingState> = flow.asStateFlow()
    override suspend fun commit(transform: (StatsPairingState) -> StatsPairingState) = flow.update(transform)
}
