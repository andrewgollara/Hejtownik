@file:OptIn(ExperimentalTime::class)

package pl.hejtownik.core.auth

import kotlinx.serialization.json.Json
import pl.hejtownik.core.api.RefreshOutcome
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

class AuthValueTypesTest {

    private val session = Session(
        accessToken = "ACCESS-TOKEN-SECRET",
        refreshToken = "REFRESH-TOKEN-SECRET",
        expiresAtEpochMillis = 1_800_000_000_000L,
        username = "kasia",
        cookies = mapOf("__Secure-authjs.session-token" to "COOKIE-SECRET"),
    )

    @Test
    fun sessionExposesExpiryAsInstant() {
        assertEquals(Instant.fromEpochMilliseconds(1_800_000_000_000L), session.expiresAt)
    }

    @Test
    fun sessionRoundTripsThroughJson() {
        val json = Json { ignoreUnknownKeys = true }
        val text = json.encodeToString(Session.serializer(), session)
        assertEquals(session, json.decodeFromString(Session.serializer(), text))
    }

    @Test
    fun sessionToStringRedactsSecretsButKeepsUsername() {
        val text = session.toString()
        assertTrue("kasia" in text)
        assertFalse("ACCESS-TOKEN-SECRET" in text)
        assertFalse("REFRESH-TOKEN-SECRET" in text)
        assertFalse("COOKIE-SECRET" in text)
    }

    @Test
    fun credentialsToStringRedactsPassword() {
        val text = Credentials("kasia", "p%6m*V!\"a@U H").toString()
        assertTrue("kasia" in text)
        assertFalse("p%6m*V!\"a@U H" in text)
    }

    @Test
    fun loginResultOkToStringRedactsTheSession() {
        val text = LoginResult.Ok(session).toString()
        assertTrue("kasia" in text, "positive control: the non-secret username is printed, so the check below can fail")
        assertFalse("ACCESS-TOKEN-SECRET" in text)
        assertFalse("REFRESH-TOKEN-SECRET" in text)
        assertFalse("COOKIE-SECRET" in text)
    }

    @Test
    fun refreshedOutcomeToStringRedactsToken() {
        assertFalse("ACCESS-TOKEN-SECRET" in RefreshOutcome.Refreshed("ACCESS-TOKEN-SECRET").toString())
    }

    @Test
    fun loggedInStateCarriesNoToken() {
        val state: SessionState = SessionState.LoggedIn(session.username, session.expiresAt)
        assertEquals("kasia", (state as SessionState.LoggedIn).username)
        assertFalse("ACCESS-TOKEN-SECRET" in state.toString())
    }

    @Test
    fun networkErrorToStringDoesNotDumpTheCauseMessage() {
        val error = LoginError.Network(IllegalStateException("body: ACCESS-TOKEN-SECRET"))
        assertFalse("ACCESS-TOKEN-SECRET" in error.toString())
    }
}
