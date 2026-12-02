@file:OptIn(ExperimentalTime::class)

package pl.hejtownik.core.auth

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@Serializable
data class Session(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String? = null,
    @SerialName("expires_at_epoch_ms") val expiresAtEpochMillis: Long,
    val username: String,

    val cookies: Map<String, String> = emptyMap(),
) {
    val expiresAt: Instant get() = Instant.fromEpochMilliseconds(expiresAtEpochMillis)

    override fun toString(): String =
        "Session(username=$username, expiresAt=$expiresAt, accessToken=<redacted>, refreshToken=<redacted>, cookies=<redacted:${cookies.size}>)"
}

sealed interface SessionState {

    data object Unknown : SessionState

    data class LoggedOut(val reason: LoginError?) : SessionState

    data class LoggedIn(val username: String, val expiresAt: Instant) : SessionState
}
