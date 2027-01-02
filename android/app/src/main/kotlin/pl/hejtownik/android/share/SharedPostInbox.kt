package pl.hejtownik.android.share

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import pl.hejtownik.core.share.SharedPost
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random

class PendingShare(val token: Int, val post: SharedPost, val loginAsked: Boolean = false) {
    override fun toString() = "PendingShare"
}

class SharedPostToken(val value: Int) {
    override fun toString() = "SharedPostToken"
}

class SharedPostInbox {
    private companion object {
        const val TOKEN_RANGE = 1 shl 20
    }

    private val counter = AtomicInteger(Random.nextInt(0, TOKEN_RANGE))
    private val untouchedTokens = mutableSetOf<Int>()
    private val _pending = MutableStateFlow<PendingShare?>(null)
    val pending: StateFlow<PendingShare?> = _pending.asStateFlow()

    fun offer(post: SharedPost) {
        _pending.value = PendingShare(token = counter.incrementAndGet(), post = post)
    }

    fun take(token: Int): SharedPost? {
        while (true) {
            val held = _pending.value ?: return null
            if (held.token != token) return null
            if (_pending.compareAndSet(held, null)) {
                synchronized(untouchedTokens) { untouchedTokens += token }
                return held.post
            }
        }
    }

    fun untouched(): Set<Int> = synchronized(untouchedTokens) { untouchedTokens.toSet() }

    fun markSettled(token: Int) {
        synchronized(untouchedTokens) { untouchedTokens -= token }
    }

    fun markLoginAsked() {
        _pending.update { held -> held?.let { PendingShare(it.token, it.post, loginAsked = true) } }
    }

    fun clear() {
        _pending.value = null
        synchronized(untouchedTokens) { untouchedTokens.clear() }
    }

    override fun toString() = "SharedPostInbox"
}
