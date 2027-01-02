package pl.hejtownik.android.commandcenter

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import pl.hejtownik.core.livewatch.HistorySnapshot

data class HistoryGeneration(val wipes: Long, val accounts: Long)

interface HistoryVault {
    val generation: StateFlow<HistoryGeneration>

    val persists: Boolean

    suspend fun load(): HistorySnapshot?

    suspend fun save(snapshot: HistorySnapshot, generation: HistoryGeneration): Boolean

    object None : HistoryVault {
        override val generation: StateFlow<HistoryGeneration> = MutableStateFlow(HistoryGeneration(0, 0))
        override val persists: Boolean = false
        override suspend fun load(): HistorySnapshot? = null
        override suspend fun save(snapshot: HistorySnapshot, generation: HistoryGeneration): Boolean = true
    }
}
