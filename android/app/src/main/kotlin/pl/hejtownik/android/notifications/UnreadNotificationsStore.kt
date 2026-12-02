package pl.hejtownik.android.notifications

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class UnreadNotificationsStore {
    private val _count = MutableStateFlow(0)
    val count: StateFlow<Int> = _count.asStateFlow()

    @Volatile
    var epoch: Int = 0
        private set

    fun set(count: Int) {
        _count.value = count.coerceAtLeast(0)
    }

    fun clear() {
        epoch++
        _count.value = 0
    }
}
