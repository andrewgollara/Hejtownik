package pl.hejtownik.core.auth

import kotlin.time.Duration

sealed interface LoginError {

    data object InvalidCredentials : LoginError

    data class FlowChanged(val detail: String) : LoginError

    data object BotProtection : LoginError

    data class RateLimited(val retryAfter: Duration?) : LoginError

    data class Network(val cause: Throwable) : LoginError {
        override fun toString(): String = "Network(cause=${cause::class.simpleName})"
    }
}
