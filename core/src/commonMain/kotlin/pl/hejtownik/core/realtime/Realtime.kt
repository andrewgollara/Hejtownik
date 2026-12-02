package pl.hejtownik.core.realtime

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class SseEvent(val id: String?, val type: String?, val data: String) {
    override fun toString(): String = "SseEvent(id=$id, type=$type, dataLength=${data.length})"
}

class SseParser {
    private var data = StringBuilder()
    private var hasData = false
    private var type: String? = null
    private var first = true

    var lastEventId: String? = null
        private set

    var retryMillis: Long? = null
        private set

    fun feed(rawLine: String): SseEvent? {
        var line = rawLine
        if (first) {
            first = false
            line = line.removePrefix("﻿")
        }
        if (line.isEmpty()) return dispatch()
        if (line.startsWith(":")) return null
        val colon = line.indexOf(':')
        val field = if (colon < 0) line else line.substring(0, colon)
        var value = if (colon < 0) "" else line.substring(colon + 1)
        if (value.startsWith(" ")) value = value.substring(1)
        when (field) {
            "data" -> {
                if (hasData) data.append('\n')
                data.append(value)
                hasData = true
            }
            "event" -> type = value
            "id" -> if ('\u0000' !in value) {
                lastEventId = value
            }
            "retry" -> if (value.isNotEmpty() && value.all { it in '0'..'9' } && value.length <= 9) retryMillis = value.toLong()
        }
        return null
    }

    private fun dispatch(): SseEvent? {
        val event = if (hasData) SseEvent(id = lastEventId, type = type, data = data.toString()) else null
        data = StringBuilder()
        hasData = false
        type = null
        return event
    }
}

class RealtimeIoException : Exception()

class RealtimeRefusedException(val status: Int) : Exception()

interface RealtimeTransport {
    fun lines(topics: List<String>, lastEventId: String?): Flow<String>
}

class Backoff(
    private val initial: Duration = 1.seconds,
    private val max: Duration = 60.seconds,
    private val jitter: () -> Double = { kotlin.random.Random.nextDouble() * 0.25 },
) {
    fun delayFor(failure: Int): Duration {
        var d = initial
        repeat((failure - 1).coerceIn(0, 30)) { d = minOf(d * 2, max) }
        d = minOf(d, max)
        return d + d * jitter().coerceIn(0.0, 1.0)
    }
}

enum class FallbackReason { Refused, Unreachable }

sealed interface RealtimeState {
    data object Idle : RealtimeState
    data object Connecting : RealtimeState
    data object Live : RealtimeState
    data class Fallback(val reason: FallbackReason) : RealtimeState
}

class RealtimeClient(
    private val transport: RealtimeTransport,
    private val backoff: Backoff = Backoff(),
    private val maxFailures: Int = 5,
) {
    init {
        require(maxFailures >= 1)
    }

    private val _state = MutableStateFlow<RealtimeState>(RealtimeState.Idle)
    val state: StateFlow<RealtimeState> = _state.asStateFlow()

    fun events(topics: List<String>): Flow<SseEvent> = channelFlow {
        val parser = SseParser()
        var failures = 0
        while (true) {
            _state.value = RealtimeState.Connecting
            try {
                transport.lines(topics, parser.lastEventId).collect { line ->
                    parser.feed(line)?.let {
                        failures = 0
                        _state.value = RealtimeState.Live
                        send(it)
                    }
                }
                failures += 1
            } catch (e: CancellationException) {
                throw e
            } catch (e: RealtimeRefusedException) {
                _state.value = RealtimeState.Fallback(FallbackReason.Refused)
                return@channelFlow
            } catch (e: Exception) {
                failures += 1
            }
            if (failures >= maxFailures) {
                _state.value = RealtimeState.Fallback(FallbackReason.Unreachable)
                return@channelFlow
            }
            val wait = parser.retryMillis?.milliseconds ?: backoff.delayFor(failures)
            delay(wait)
        }
    }
}

object RealtimeGate {
    const val NATIVE_AUTH_VERIFIED: Boolean = false

    fun isAvailable(enabledByUser: Boolean): Boolean = NATIVE_AUTH_VERIFIED && enabledByUser
}

object RealtimeTopics {
    private val SAFE = Regex("^[A-Za-z0-9_.-]{1,64}$")

    fun forUser(username: String): List<String>? {
        if (!SAFE.matches(username) || username.all { it == '.' }) return null
        val base = "http://hejto.pl/users/$username"
        return listOf("$base/notifications", "$base/notifications-read", "$base/account", "$base/conversations")
    }
}
