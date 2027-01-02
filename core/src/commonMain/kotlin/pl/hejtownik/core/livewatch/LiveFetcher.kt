package pl.hejtownik.core.livewatch

import kotlinx.coroutines.delay
import pl.hejtownik.core.api.ApiError
import kotlin.random.Random
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

sealed interface FetchOutcome {
    val requests: Int?

    data class Success(val newItems: Int = 0, override val requests: Int? = null) : FetchOutcome

    data class Unauthorized(override val requests: Int? = null) : FetchOutcome

    data class Forbidden(override val requests: Int? = null) : FetchOutcome

    data class RateLimited(val retryAfter: Duration? = null, override val requests: Int? = null) : FetchOutcome

    data class Unavailable(val offline: Boolean = false, override val requests: Int? = null) : FetchOutcome

    data class BadShape(override val requests: Int? = null) : FetchOutcome
}

fun interface LiveFetcher {
    suspend fun fetch(source: LiveSource): FetchOutcome
}

class RequestSpacer(private val clock: Clock, private val random: () -> Double = { Random.nextDouble() }) {
    private var lastEnd: Instant? = null

    suspend fun <T> spaced(block: suspend () -> T): T {
        lastEnd?.let { end ->
            val wait = end + LiveCadence.minSpacing + LiveCadence.spacingJitter * random() - clock.now()
            if (wait > Duration.ZERO) delay(wait)
        }
        try {
            return block()
        } finally {
            lastEnd = clock.now()
        }
    }
}

fun ApiError.toFetchOutcome(): FetchOutcome = when (this) {
    ApiError.Unauthorized, is ApiError.LoginFailed -> FetchOutcome.Unauthorized()
    ApiError.Forbidden -> FetchOutcome.Forbidden()
    is ApiError.RateLimited -> FetchOutcome.RateLimited(retryAfter)
    ApiError.Challenge -> FetchOutcome.RateLimited(5.minutes)
    is ApiError.Server -> FetchOutcome.Unavailable(offline = false)
    is ApiError.Network -> FetchOutcome.Unavailable(offline = true)
    ApiError.NotFound, ApiError.Conflict, ApiError.Locked, is ApiError.Validation, is ApiError.Decoding -> FetchOutcome.BadShape()
}
