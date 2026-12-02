package pl.hejtownik.android.login

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.R
import pl.hejtownik.android.ui.loginErrorMessageRes
import pl.hejtownik.core.auth.Credentials
import pl.hejtownik.core.auth.LoginError
import pl.hejtownik.core.auth.LoginResult
import pl.hejtownik.core.auth.LoginStrategy
import pl.hejtownik.core.auth.SecretStore
import pl.hejtownik.core.auth.Session
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.auth.SessionStore
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

@OptIn(ExperimentalCoroutinesApi::class)
class LoginViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class MemorySecretStore : SecretStore {
        private val values = mutableMapOf<String, String>()
        override suspend fun read(key: String): String? = values[key]
        override suspend fun write(key: String, value: String) { values[key] = value }
        override suspend fun remove(key: String) { values.remove(key) }
    }

    private class ScriptedSite : LoginStrategy {
        val received = mutableListOf<Credentials>()
        var gate: CompletableDeferred<Unit>? = null
        var answer: (Credentials) -> LoginResult = { LoginResult.Ok(sessionFor(it.username)) }

        override suspend fun login(credentials: Credentials): LoginResult {

            val reply = answer
            val waiting = gate
            received += credentials
            waiting?.await()
            return reply(credentials)
        }
    }

    private val site = ScriptedSite()
    private val secrets = SessionStore(MemorySecretStore())
    private val manager = SessionManager(loginStrategy = site, store = secrets, workContext = dispatcher)
    private val handle = SavedStateHandle()

    private suspend fun TestScope.viewModel(
        session: SessionManager = manager,
        saved: SavedStateHandle = handle,
    ): LoginViewModel {
        session.restore()
        val viewModel = LoginViewModel(session, saved)
        backgroundScope.launch { viewModel.state.collect { } }
        runCurrent()
        return viewModel
    }

    private val LoginViewModel.current get() = state.value

    private fun LoginViewModel.fillIn(username: String = "kasia") {
        onUsernameChange(username)
        onPasswordEntered(true)
    }

    @Test
    fun startsEmptyWithRememberPasswordOn() = runTest(dispatcher) {
        val viewModel = viewModel()
        assertEquals(
            LoginUiState(username = "", rememberPassword = true, showPassword = false, loading = false, error = null),
            viewModel.current,
        )
        assertFalse(viewModel.current.canSubmit)
    }

    @Test
    fun theButtonNeedsAUsernameAPasswordAndNoRequestInFlight() = runTest(dispatcher) {
        val viewModel = viewModel()
        assertFalse(viewModel.current.canSubmit)
        viewModel.onUsernameChange("kasia")
        runCurrent()
        assertFalse(viewModel.current.canSubmit, "no password yet")
        viewModel.onPasswordEntered(true)
        runCurrent()
        assertTrue(viewModel.current.canSubmit)
        viewModel.onUsernameChange("   ")
        runCurrent()
        assertFalse(viewModel.current.canSubmit, "a blank username is no username")
        viewModel.onUsernameChange("kasia")
        viewModel.onPasswordEntered(false)
        runCurrent()
        assertFalse(viewModel.current.canSubmit, "the password was deleted again")
    }

    @Test
    fun showPasswordIsAToggleThatDefaultsToHidden() = runTest(dispatcher) {
        val viewModel = viewModel()
        assertFalse(viewModel.current.showPassword)
        viewModel.onShowPasswordChange(true)
        runCurrent()
        assertTrue(viewModel.current.showPassword)
        viewModel.onShowPasswordChange(false)
        runCurrent()
        assertFalse(viewModel.current.showPassword)
    }

    @Test
    fun theUsernameAndTheRememberChoiceSurviveRotationAndProcessDeath() = runTest(dispatcher) {
        val first = viewModel()
        first.onUsernameChange("kasia@example.invalid")
        first.onRememberPasswordChange(false)
        first.onShowPasswordChange(true)
        runCurrent()

        val reborn = viewModel(session = manager, saved = handle)
        assertEquals("kasia@example.invalid", reborn.current.username)
        assertFalse(reborn.current.rememberPassword)
        assertFalse(reborn.current.showPassword, "a revealed password is hidden again")
        assertFalse(reborn.current.canSubmit, "the password did not come back, so there is nothing to submit")
    }

    @Test
    fun aGarbledSavedValueFallsBackToTheDefault() = runTest(dispatcher) {
        val garbled = SavedStateHandle().apply {
            set(LoginViewModel.KEY_USERNAME, 42)
            set(LoginViewModel.KEY_REMEMBER, "maybe")
        }
        val viewModel = viewModel(saved = garbled)
        assertEquals("", viewModel.current.username)
        assertTrue(viewModel.current.rememberPassword)
    }

    @Test
    fun aSuccessfulLoginSendsTheTrimmedUsernameAndThePasswordAsTyped() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.fillIn(username = "  kasia  ")
        viewModel.login(PASSWORD)
        advanceUntilIdle()
        val sent = site.received.single()
        assertEquals("kasia", sent.username)
        assertEquals(PASSWORD, sent.password, "the password is not trimmed or changed")
        assertIs<SessionState.LoggedIn>(manager.state.value)
        assertNull(viewModel.current.error)
    }

    @Test
    fun theFormIsBusyWhileTheRequestRunsAndOnceTheSessionExistsUntilTheScreenIsGone() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.fillIn()
        site.gate = CompletableDeferred()
        viewModel.login(PASSWORD)
        runCurrent()
        assertTrue(viewModel.current.loading, "disabled fields and a spinner in the button")
        assertFalse(viewModel.current.canSubmit)
        assertNull(viewModel.current.error)

        site.gate!!.complete(Unit)
        advanceUntilIdle()
        assertIs<SessionState.LoggedIn>(manager.state.value)

        assertTrue(viewModel.current.loading)
        assertFalse(viewModel.current.canSubmit)
    }

    @Test
    fun aSecondSubmitWhileTheFirstIsInFlightIsIgnored() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.fillIn()
        site.gate = CompletableDeferred()
        viewModel.login(PASSWORD)
        viewModel.login(PASSWORD)
        viewModel.login(PASSWORD)
        runCurrent()
        assertEquals(1, site.received.size)
        site.gate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(1, site.received.size)
    }

    @Test
    fun aSubmitInTheFadeOutAfterASuccessfulLoginIsIgnored() = runTest(dispatcher) {

        val viewModel = viewModel()
        viewModel.fillIn()
        viewModel.login(PASSWORD)
        advanceUntilIdle()
        assertIs<SessionState.LoggedIn>(manager.state.value)
        viewModel.login(PASSWORD)
        advanceUntilIdle()
        assertEquals(1, site.received.size, "a second login would replace the session for nothing")
    }

    @Test
    fun afterAFailureTheFormCanBeSubmittedAgain() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.fillIn()
        site.answer = { LoginResult.Err(LoginError.InvalidCredentials) }
        viewModel.login("first-wrong-guess")
        advanceUntilIdle()
        assertFalse(viewModel.current.loading)
        viewModel.onPasswordEntered(true)
        runCurrent()
        assertTrue(viewModel.current.canSubmit)
        viewModel.login("second-wrong-guess")
        advanceUntilIdle()
        assertEquals(2, site.received.size)
    }

    @Test
    fun anIncompleteFormIsNeverSent() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.login(PASSWORD)
        viewModel.onUsernameChange("  ")
        viewModel.login(PASSWORD)
        viewModel.onUsernameChange("kasia")
        viewModel.login("")
        advanceUntilIdle()
        assertEquals(emptyList(), site.received)
        assertFalse(viewModel.current.loading)
        assertNull(viewModel.current.error)
    }

    private suspend fun TestScope.failWith(error: LoginError): LoginViewModel {
        val viewModel = viewModel()
        viewModel.fillIn()
        site.answer = { LoginResult.Err(error) }
        viewModel.login(PASSWORD)
        advanceUntilIdle()
        return viewModel
    }

    @Test
    fun eachKindOfFailureIsShownByItsTypeAndLeavesTheFormUsable() = runTest(dispatcher) {
        val expected = mapOf<LoginError, Int>(
            LoginError.InvalidCredentials to R.string.login_error_invalid_credentials,
            LoginError.Network(RuntimeException("reset")) to R.string.login_error_network,
            LoginError.RateLimited(null) to R.string.login_error_rate_limited,
            LoginError.RateLimited(3.minutes) to R.string.login_error_rate_limited_minutes_few,
            LoginError.BotProtection to R.string.login_error_bot_protection,
            LoginError.FlowChanged("callback answered 200") to R.string.login_error_flow_changed,
        )
        for ((error, message) in expected) {
            val viewModel = failWith(error)
            val shown = checkNotNull(viewModel.current.error) { "no error shown for $error" }
            assertEquals(message, loginErrorMessageRes(shown), "message for $error")
            assertFalse(viewModel.current.loading, "the form is enabled again after $error")
            assertEquals(1, viewModel.current.passwordResets, "the password field is emptied after $error")
            assertTrue(manager.state.value is SessionState.LoggedOut, "a failed login starts no session ($error)")
            site.received.clear()
        }
    }

    @Test
    fun theUsernameIsKeptAfterAFailureSoOnlyThePasswordHasToBeTypedAgain() = runTest(dispatcher) {
        val viewModel = failWith(LoginError.InvalidCredentials)
        assertEquals("kasia", viewModel.current.username)
        assertTrue(viewModel.current.rememberPassword)
    }

    @Test
    fun theNextAttemptClearsTheOldError() = runTest(dispatcher) {
        val viewModel = failWith(LoginError.Network(RuntimeException("reset")))
        assertIs<LoginError.Network>(viewModel.current.error)
        site.gate = CompletableDeferred()
        viewModel.onPasswordEntered(true)
        viewModel.login(PASSWORD)
        runCurrent()
        assertNull(viewModel.current.error, "the old message goes while the new attempt runs")
        assertTrue(viewModel.current.loading)
    }

    @Test
    fun theErrorCanBeDismissedWhenTheScreenIsLeft() = runTest(dispatcher) {
        val viewModel = failWith(LoginError.InvalidCredentials)
        viewModel.clearError()
        runCurrent()
        assertNull(viewModel.current.error)
        assertEquals("kasia", viewModel.current.username)
    }

    @Test
    fun leavingTheScreenHidesAShownPasswordAgain() = runTest(dispatcher) {

        val viewModel = viewModel()
        viewModel.onShowPasswordChange(true)
        runCurrent()
        assertTrue(viewModel.current.showPassword)
        viewModel.clearError()
        runCurrent()
        assertFalse(viewModel.current.showPassword)
    }

    @Test
    fun theFailureOfAnAttemptThePersonLeftBehindIsNotWaitingNextTime() = runTest(dispatcher) {

        val viewModel = viewModel()
        viewModel.fillIn()
        site.gate = CompletableDeferred()
        site.answer = { LoginResult.Err(LoginError.Network(RuntimeException("timeout"))) }
        viewModel.login(PASSWORD)
        runCurrent()
        viewModel.clearError()
        site.gate!!.complete(Unit)
        advanceUntilIdle()
        assertNull(viewModel.current.error, "an abandoned attempt leaves no message behind")
        assertFalse(viewModel.current.loading, "the form is free again when the request has ended")
        assertEquals(1, viewModel.current.passwordResets, "the password field is still emptied")
    }

    @Test
    fun anAttemptMadeAfterComingBackShowsItsOwnFailure() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.fillIn()
        site.gate = CompletableDeferred()
        site.answer = { LoginResult.Err(LoginError.Network(RuntimeException("timeout"))) }
        viewModel.login(PASSWORD)
        runCurrent()
        viewModel.clearError()
        site.gate!!.complete(Unit)
        advanceUntilIdle()

        viewModel.onPasswordEntered(true)
        site.gate = null
        site.answer = { LoginResult.Err(LoginError.InvalidCredentials) }
        viewModel.login(PASSWORD)
        advanceUntilIdle()
        assertEquals(LoginError.InvalidCredentials, viewModel.current.error)
    }

    @Test
    fun anAttemptThatIsStillTheCurrentOneShowsItsFailureWhenItEnds() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.fillIn()
        site.gate = CompletableDeferred()
        site.answer = { LoginResult.Err(LoginError.InvalidCredentials) }
        viewModel.login(PASSWORD)
        runCurrent()
        assertNull(viewModel.current.error)
        site.gate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(LoginError.InvalidCredentials, viewModel.current.error)
    }

    @Test
    fun theSessionStateDecidesNotTheResultOfALoginThatWasOvertaken() = runTest(dispatcher) {

        val viewModel = viewModel()
        viewModel.fillIn()
        val firstAnswerOpens = CompletableDeferred<Unit>()
        site.gate = firstAnswerOpens
        site.answer = { LoginResult.Err(LoginError.InvalidCredentials) }
        viewModel.login(PASSWORD)
        runCurrent()

        site.gate = null
        site.answer = { LoginResult.Ok(sessionFor(it.username)) }
        manager.login(Credentials("kasia", "another-made-up-password"))
        assertIs<SessionState.LoggedIn>(manager.state.value)
        firstAnswerOpens.complete(Unit)
        advanceUntilIdle()
        assertNull(viewModel.current.error, "a session exists: no error message on top of it")
    }

    @Test
    fun aLoginThatLogoutOvertookIsAnErrorFromTheResultBecauseTheStateCannotSayMore() = runTest(dispatcher) {

        val viewModel = viewModel()
        viewModel.fillIn()
        site.gate = CompletableDeferred()
        viewModel.login(PASSWORD)
        runCurrent()
        manager.logout()
        site.gate!!.complete(Unit)
        advanceUntilIdle()
        assertIs<SessionState.LoggedOut>(manager.state.value)
        assertIs<LoginError.Network>(viewModel.current.error)
        assertFalse(viewModel.current.loading)
    }

    @Test
    fun withRememberPasswordOnTheManagerKeepsThePasswordForSilentRenewal() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.fillIn()
        viewModel.login(PASSWORD)
        advanceUntilIdle()
        assertEquals(PASSWORD, secrets.loadPassword())
    }

    @Test
    fun withRememberPasswordOffNothingIsStoredButTheSession() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.fillIn()
        viewModel.onRememberPasswordChange(false)
        viewModel.login(PASSWORD)
        advanceUntilIdle()
        assertIs<SessionState.LoggedIn>(manager.state.value)
        assertNull(secrets.loadPassword())
    }

    @Test
    fun thePasswordIsNeverInTheStateItsToStringOrTheSavedState() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.fillIn()
        viewModel.onRememberPasswordChange(true)
        val everySeen = mutableListOf<String>()
        fun snapshot() {
            everySeen += viewModel.current.toString()
            everySeen += handle.keys().map { key -> "$key=${handle.get<Any?>(key)}" }
        }

        snapshot()
        site.gate = CompletableDeferred()
        site.answer = { LoginResult.Err(LoginError.FlowChanged("detail")) }
        viewModel.login(PASSWORD)
        runCurrent()
        snapshot()
        site.gate!!.complete(Unit)
        advanceUntilIdle()
        snapshot()
        viewModel.onPasswordEntered(true)
        site.gate = null
        site.answer = { LoginResult.Ok(sessionFor(it.username)) }
        viewModel.login(PASSWORD)
        advanceUntilIdle()
        snapshot()

        for (text in everySeen) assertFalse(PASSWORD in text, "the password leaked into: $text")
        assertEquals(
            setOf(LoginViewModel.KEY_USERNAME, LoginViewModel.KEY_REMEMBER),
            handle.keys(),
            "only the username and the remember choice are saved",
        )
    }

    @Test
    fun theStateOnlyPrintsTheTypeOfAnErrorNotItsPayload() = runTest(dispatcher) {
        val viewModel = failWith(LoginError.FlowChanged("a detail that quotes the site"))
        assertFalse("quotes the site" in viewModel.current.toString())
        assertTrue("FlowChanged" in viewModel.current.toString())
    }

    private companion object {

        const val PASSWORD = "Tr0ub4dor&3-not-a-real-password"

        const val FAR_FUTURE = 4_102_444_800_000L

        fun sessionFor(username: String) = Session(accessToken = "fake-token", expiresAtEpochMillis = FAR_FUTURE, username = username)
    }
}
