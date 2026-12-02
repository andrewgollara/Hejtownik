package pl.hejtownik.core.auth

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

class SessionStore(
    private val secretStore: SecretStore,
    private val json: Json = Json { ignoreUnknownKeys = true },
) {

    suspend fun loadSession(): Session? {
        val text = secretStore.read(KEY_SESSION) ?: return null
        val session = try {
            json.decodeFromString(Session.serializer(), text)
        } catch (e: SerializationException) {
            null
        } catch (e: IllegalArgumentException) {
            null
        }
        if (session == null) swallowingFailures(Unit) { secretStore.remove(KEY_SESSION) }
        return session
    }

    suspend fun saveSession(session: Session) {
        secretStore.write(KEY_SESSION, json.encodeToString(Session.serializer(), session))
    }

    suspend fun clearSession() = secretStore.remove(KEY_SESSION)

    suspend fun loadPassword(): String? = secretStore.read(KEY_PASSWORD)

    suspend fun savePassword(password: String) = secretStore.write(KEY_PASSWORD, password)

    suspend fun clearPassword() = secretStore.remove(KEY_PASSWORD)

    companion object {
        const val KEY_SESSION = "session"
        const val KEY_PASSWORD = "password"
    }
}
