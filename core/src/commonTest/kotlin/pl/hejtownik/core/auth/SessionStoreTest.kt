package pl.hejtownik.core.auth

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SessionStoreTest {

    private val secrets = InMemorySecretStore()
    private val store = SessionStore(secrets)
    private val session = Session(
        accessToken = "ACCESS",
        refreshToken = "REFRESH",
        expiresAtEpochMillis = 1_800_000_000_000L,
        username = "kasia",
        cookies = mapOf("sesscookie" to "a|b", "__Secure-authjs.session-token" to "jwt"),
    )

    private val storage = InMemoryStorage()
    private val encryptedStore = SessionStore(EncryptedSecretStore(XorCipher(), storage))

    @Test
    fun sessionRoundTrips() = runTest {
        store.saveSession(session)
        assertEquals(session, store.loadSession())
    }

    @Test
    fun clearingTheSessionKeepsThePassword() = runTest {
        store.saveSession(session)
        store.savePassword("p%6m*V!\"a@U H")
        store.clearSession()
        assertNull(store.loadSession())
        assertEquals("p%6m*V!\"a@U H", store.loadPassword())
    }

    @Test
    fun passwordRoundTripsAndClears() = runTest {
        assertNull(store.loadPassword())
        store.savePassword("p%6m*V!\"a@U H")
        assertEquals("p%6m*V!\"a@U H", store.loadPassword())
        store.clearPassword()
        assertNull(store.loadPassword())
    }

    @Test
    fun corruptStoredSessionLoadsAsNull() = runTest {
        secrets.write(SessionStore.KEY_SESSION, "{not json")
        assertNull(store.loadSession())
        secrets.write(SessionStore.KEY_SESSION, """{"username":"only"}""")
        assertNull(store.loadSession())
    }

    @Test
    fun sessionAndPasswordUseDistinctKeys() = runTest {
        store.saveSession(session)
        store.savePassword("pw")
        assertFalse(secrets.read(SessionStore.KEY_SESSION).orEmpty().contains("pw"))
        assertEquals("pw", secrets.read(SessionStore.KEY_PASSWORD))
    }

    @Test
    fun corruptJsonLoadsAsNullAndRemovesTheSession() = runTest {
        secrets.write(SessionStore.KEY_SESSION, "{not json")
        assertNull(store.loadSession())
        assertNull(secrets.read(SessionStore.KEY_SESSION))
    }

    @Test
    fun schemaMismatchWithSecretsInTheBlobLoadsAsNullAndRemovesIt() = runTest {

        secrets.write(SessionStore.KEY_SESSION, """{"access_token":"LEAK-ME","refresh_token":"LEAK-ME-TOO","username":"x"}""")
        assertNull(store.loadSession())
        assertNull(secrets.read(SessionStore.KEY_SESSION))
    }

    @Test
    fun corruptJsonDoesNotTouchThePassword() = runTest {
        secrets.write(SessionStore.KEY_SESSION, "{not json")
        store.savePassword("pw")
        assertNull(store.loadSession())
        assertEquals("pw", store.loadPassword())
    }

    @Test
    fun undecryptableSessionBlobMeansNoSessionAndIsDeleted() = runTest {

        SessionStore(EncryptedSecretStore(TaggedXorCipher(0x11), storage)).saveSession(session)
        val otherDevice = SessionStore(EncryptedSecretStore(TaggedXorCipher(0x5A), storage))

        assertNull(otherDevice.loadSession())
        assertTrue(storage.map.isEmpty(), "the undecryptable blob must be gone")
    }

    @Test
    fun theStoredSessionHoldsNoPlaintextTokensOrCookies() = runTest {
        encryptedStore.saveSession(session)
        val stored = storage.map.values.joinToString()
        for (secret in listOf("ACCESS", "REFRESH", "a|b", "jwt", "sesscookie", "kasia")) {
            assertFalse(secret in stored, "plaintext '$secret' reached the storage")
        }
        assertEquals(session, encryptedStore.loadSession())
    }

    @Test
    fun storageKeysAreTheFixedNamesOnly() = runTest {
        encryptedStore.saveSession(session)
        encryptedStore.savePassword("pw")
        assertEquals(setOf("session", "password"), storage.map.keys)
    }

    @Test
    fun aServerSuppliedUsernameNeverBecomesAStorageKey() = runTest {
        encryptedStore.saveSession(session.copy(username = "../../etc/passwd"))
        assertEquals(setOf("session"), storage.map.keys)
        assertEquals("../../etc/passwd", encryptedStore.loadSession()?.username)
    }

    @Test
    fun logoutClearsSessionCookiesAndPasswordFromStorage() = runTest {

        encryptedStore.saveSession(session)
        encryptedStore.savePassword("pw")
        encryptedStore.clearSession()
        encryptedStore.clearPassword()
        assertTrue(storage.map.isEmpty(), "left behind: ${storage.map.keys}")
    }

    @Test
    fun passwordToggleOffDeletesOnlyThePassword() = runTest {
        encryptedStore.saveSession(session)
        encryptedStore.savePassword("pw")
        encryptedStore.clearPassword()
        assertNull(encryptedStore.loadPassword())
        assertEquals(setOf("session"), storage.map.keys)
        assertEquals(session, encryptedStore.loadSession())
    }
}
