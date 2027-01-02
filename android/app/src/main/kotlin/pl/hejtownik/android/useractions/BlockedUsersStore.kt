package pl.hejtownik.android.useractions

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import pl.hejtownik.core.model.Comment

class BlockedUsersStore {
    private val _names = MutableStateFlow<Set<String>>(emptySet())

    val names: StateFlow<Set<String>> = _names.asStateFlow()

    private val _fullyLoaded = MutableStateFlow(false)

    val fullyLoaded: StateFlow<Boolean> = _fullyLoaded.asStateFlow()

    @Volatile
    var generation: Int = 0
        private set

    fun isBlocked(name: String): Boolean = name.trim().lowercase() in _names.value

    fun set(name: String, blocked: Boolean) {
        val key = name.trim().lowercase()
        if (key.isEmpty()) return
        _names.update { if (blocked) it + key else it - key }
    }

    fun setIfCurrent(generation: Int, name: String, blocked: Boolean) {
        if (generation == this.generation) set(name, blocked)
    }

    fun markFullyLoadedIfCurrent(generation: Int) {
        if (generation == this.generation) _fullyLoaded.value = true
    }

    fun clear() {
        generation++
        _fullyLoaded.value = false
        _names.value = emptySet()
    }
}

private const val FILTER_MAX_DEPTH = 64

fun List<Comment>.withoutAuthors(isBlocked: (String) -> Boolean): List<Comment> =
    if (isEmpty()) this else filterAuthors(isBlocked, depth = 0)

private fun List<Comment>.filterAuthors(
    isBlocked: (String) -> Boolean,
    depth: Int,
): List<Comment> {
    if (isEmpty() || depth >= FILTER_MAX_DEPTH) return this
    val result = ArrayList<Comment>(size)
    var changed = false
    for (comment in this) {
        val replies = comment.replies.filterAuthors(isBlocked, depth + 1)
        if (isBlocked(comment.author.username)) {
            result += replies
            changed = true
        } else if (replies === comment.replies) {
            result += comment
        } else {
            result += comment.copy(replies = replies)
            changed = true
        }
    }
    return if (changed) result else this
}
