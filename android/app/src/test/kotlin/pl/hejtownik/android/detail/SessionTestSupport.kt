package pl.hejtownik.android.detail

import kotlinx.coroutines.CoroutineDispatcher
import pl.hejtownik.core.auth.Credentials
import pl.hejtownik.core.auth.LoginError
import pl.hejtownik.core.auth.LoginResult
import pl.hejtownik.core.auth.LoginStrategy
import pl.hejtownik.core.auth.SecretStore
import pl.hejtownik.core.auth.Session
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionStore

internal class MemorySecretStore : SecretStore {
    private val values = mutableMapOf<String, String>()
    override suspend fun read(key: String): String? = values[key]
    override suspend fun write(key: String, value: String) { values[key] = value }
    override suspend fun remove(key: String) { values.remove(key) }
}

internal object NeverLogin : LoginStrategy {
    override suspend fun login(credentials: Credentials): LoginResult = LoginResult.Err(LoginError.FlowChanged("unused"))
}

internal suspend fun guestSession(dispatcher: CoroutineDispatcher): SessionManager =
    SessionManager(NeverLogin, SessionStore(MemorySecretStore()), workContext = dispatcher).also { it.restore() }

internal suspend fun loggedInSession(dispatcher: CoroutineDispatcher): SessionManager {
    val store = SessionStore(MemorySecretStore())
    store.saveSession(Session(accessToken = "fake-token", expiresAtEpochMillis = 4_102_444_800_000L, username = "kasia"))
    return SessionManager(NeverLogin, store, workContext = dispatcher).also { it.restore() }
}

internal object AcceptingLogin : LoginStrategy {
    override suspend fun login(credentials: Credentials): LoginResult =
        LoginResult.Ok(Session(accessToken = "fake-token", expiresAtEpochMillis = 4_102_444_800_000L, username = credentials.username))
}

internal suspend fun guestWhoCanLogIn(dispatcher: CoroutineDispatcher): SessionManager =
    SessionManager(AcceptingLogin, SessionStore(MemorySecretStore()), workContext = dispatcher).also { it.restore() }

internal val FakeCredentials = Credentials(username = "kasia", password = "not-a-real-password")

internal fun unrestoredSession(dispatcher: CoroutineDispatcher): SessionManager =
    SessionManager(NeverLogin, SessionStore(MemorySecretStore()), workContext = dispatcher)
