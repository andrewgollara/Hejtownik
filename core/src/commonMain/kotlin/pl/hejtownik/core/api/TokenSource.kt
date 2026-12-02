package pl.hejtownik.core.api

import pl.hejtownik.core.auth.LoginError

interface TokenSource {
    suspend fun accessToken(): String?
    suspend fun refreshAfterUnauthorized(rejectedToken: String): RefreshOutcome
}

sealed interface RefreshOutcome {
    data class Refreshed(val accessToken: String) : RefreshOutcome {
        override fun toString(): String = "Refreshed(accessToken=<redacted>)"
    }

    data class Failed(val error: LoginError) : RefreshOutcome

    data object LoggedOut : RefreshOutcome
}
