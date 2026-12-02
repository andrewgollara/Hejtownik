package pl.hejtownik.core.auth

sealed interface LoginResult {
    data class Ok(val session: Session) : LoginResult
    data class Err(val error: LoginError) : LoginResult
}

interface LoginStrategy {
    suspend fun login(credentials: Credentials): LoginResult

    suspend fun renewFromCookies(session: Session): LoginResult? = null
}
