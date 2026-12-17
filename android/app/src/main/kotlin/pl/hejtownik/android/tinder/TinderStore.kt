package pl.hejtownik.android.tinder

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

interface TinderStore {
    val state: StateFlow<TinderState>
    fun update(transform: (TinderState) -> TinderState)
    suspend fun commit(transform: (TinderState) -> TinderState)
    suspend fun clear()
}

class MemoryTinderStore(initial: TinderState = TinderState()) : TinderStore {
    private val flow = MutableStateFlow(initial)
    override val state: StateFlow<TinderState> = flow.asStateFlow()
    override fun update(transform: (TinderState) -> TinderState) = flow.update(transform)
    override suspend fun commit(transform: (TinderState) -> TinderState) = update(transform)
    override suspend fun clear() = commit { TinderState() }
}
