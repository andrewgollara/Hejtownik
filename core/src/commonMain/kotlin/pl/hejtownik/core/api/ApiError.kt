package pl.hejtownik.core.api

import pl.hejtownik.core.auth.LoginError
import kotlin.time.Duration

sealed interface ApiError {
    data object Unauthorized : ApiError
    data object Forbidden : ApiError
    data object NotFound : ApiError
    data object Conflict : ApiError
    data object Locked : ApiError

    data class RateLimited(val retryAfter: Duration?) : ApiError

    data class Validation(val detail: String, val fields: Map<String, List<String>> = emptyMap()) : ApiError

    data class Server(val status: Int) : ApiError

    data class Network(val cause: Throwable) : ApiError {
        override fun toString(): String = "Network(cause=${cause::class.simpleName})"
    }

    data class LoginFailed(val kind: LoginError) : ApiError

    data object Challenge : ApiError

    data class Decoding(val path: String, val detail: String) : ApiError
}
