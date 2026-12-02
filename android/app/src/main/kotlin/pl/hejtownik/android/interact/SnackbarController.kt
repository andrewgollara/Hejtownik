package pl.hejtownik.android.interact

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class SnackbarController(private val maxQueued: Int = 3) {

    private val lock = Any()
    private val waiting = ArrayDeque<SnackbarMessage>()
    private val _current = MutableStateFlow<SnackbarMessage?>(null)

    val current: StateFlow<SnackbarMessage?> = _current.asStateFlow()

    fun show(message: SnackbarMessage): Boolean = synchronized(lock) {
        if (_current.value?.key == message.key || waiting.any { it.key == message.key }) return false
        if (_current.value == null) {
            _current.value = message
        } else {
            waiting.addLast(message)
            while (waiting.size > maxQueued) waiting.removeFirst()
        }
        true
    }

    fun dismissed(message: SnackbarMessage) {
        synchronized(lock) {
            if (_current.value !== message) return
            _current.value = waiting.removeFirstOrNull()
        }
    }

    fun withdraw(message: SnackbarMessage) {
        synchronized(lock) {
            if (_current.value === message) {
                _current.value = waiting.removeFirstOrNull()
            } else {
                waiting.remove(message)
            }
        }
    }

    fun performAction(message: SnackbarMessage): Boolean {
        val action = message.action
        dismissed(message)
        return action?.perform() ?: false
    }
}
