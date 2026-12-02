package pl.hejtownik.android.root

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.core.auth.Credentials
import pl.hejtownik.core.auth.LoginError
import pl.hejtownik.core.auth.LoginResult
import pl.hejtownik.core.auth.LoginStrategy
import pl.hejtownik.core.auth.SecretStore
import pl.hejtownik.core.auth.Session
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionStore
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class RootViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private open class FakeSecretStore : SecretStore {
        private val values = mutableMapOf<String, String>()
        override suspend fun read(key: String): String? = values[key]
        override suspend fun write(key: String, value: String) { values[key] = value }
        override suspend fun remove(key: String) { values.remove(key) }
    }

    private class GatedSecretStore(private val gate: CompletableDeferred<Unit>) : FakeSecretStore() {
        override suspend fun read(key: String): String? {
            gate.await()
            return super.read(key)
        }
    }

    private object NeverLogin : LoginStrategy {
        override suspend fun login(credentials: Credentials): LoginResult =
            LoginResult.Err(LoginError.FlowChanged("no login in the shell tests"))
    }

    private object WrongPassword : LoginStrategy {
        override suspend fun login(credentials: Credentials): LoginResult =
            LoginResult.Err(LoginError.InvalidCredentials)
    }

    private object AcceptLogin : LoginStrategy {
        override suspend fun login(credentials: Credentials): LoginResult =
            LoginResult.Ok(Session(accessToken = "fake-token", expiresAtEpochMillis = FAR_FUTURE, username = credentials.username))
    }

    private class SwitchableLogin(var accepting: Boolean) : LoginStrategy {
        override suspend fun login(credentials: Credentials): LoginResult =
            if (accepting) AcceptLogin.login(credentials) else WrongPassword.login(credentials)
    }

    private val madeUpCredentials = Credentials(username = "kasia", password = "not-a-real-password")

    private fun sessionManager(
        store: SessionStore = SessionStore(FakeSecretStore()),
        strategy: LoginStrategy = NeverLogin,
    ) = SessionManager(loginStrategy = strategy, store = store, workContext = dispatcher)

    private suspend fun storeWithSessionFor(username: String, expiresAtEpochMillis: Long = FAR_FUTURE): SessionStore =
        SessionStore(FakeSecretStore()).also {
            it.saveSession(Session(accessToken = "fake-token", expiresAtEpochMillis = expiresAtEpochMillis, username = username))
        }

    @Test
    fun splashThenLoginWhenNothingIsStored() = runTest(dispatcher) {
        val viewModel = RootViewModel(sessionManager(), SavedStateHandle())
        viewModel.uiState.test {
            assertEquals(RootUiState.Splash, awaitItem())
            assertEquals(RootUiState.Login(), awaitItem())
        }
    }

    @Test
    fun splashThenMainWhenASessionIsStored() = runTest(dispatcher) {
        val viewModel = RootViewModel(sessionManager(storeWithSessionFor("kasia")), SavedStateHandle())
        viewModel.uiState.test {
            assertEquals(RootUiState.Splash, awaitItem())
            assertEquals(RootUiState.Main(username = "kasia"), awaitItem())
        }
    }

    @Test
    fun theSplashStaysWhileTheSessionIsStillBeingRestoredAndNeverFlashesLogin() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        val store = SessionStore(GatedSecretStore(gate)).also {

            it.saveSession(Session(accessToken = "fake-token", expiresAtEpochMillis = FAR_FUTURE, username = "kasia"))
        }
        val viewModel = RootViewModel(sessionManager(store), SavedStateHandle())
        viewModel.uiState.test {
            assertEquals(RootUiState.Splash, awaitItem())
            runCurrent()
            expectNoEvents()
            gate.complete(Unit)
            assertEquals(RootUiState.Main(username = "kasia"), awaitItem())
        }
    }

    @Test
    fun guestBrowsingShowsMainWithoutUsernameAndCanReturnToLogin() = runTest(dispatcher) {
        val viewModel = RootViewModel(sessionManager(), SavedStateHandle())
        viewModel.uiState.test {
            assertEquals(RootUiState.Splash, awaitItem())
            assertEquals(RootUiState.Login(), awaitItem())
            viewModel.browseAsGuest()
            assertEquals(RootUiState.Main(username = null), awaitItem())
            viewModel.showLogin()

            assertEquals(RootUiState.Login(fromGuest = true), awaitItem())
            viewModel.browseAsGuest()
            assertEquals(RootUiState.Main(username = null), awaitItem())
        }
    }

    @Test
    fun guestModeSurvivesViewModelRecreation() = runTest(dispatcher) {

        val handle = SavedStateHandle()
        val first = RootViewModel(sessionManager(), handle)
        first.uiState.test {
            awaitItem()
            awaitItem()
            first.browseAsGuest()
            assertEquals(RootUiState.Main(username = null), awaitItem())
        }

        val second = RootViewModel(sessionManager(), handle)
        second.uiState.test {
            assertEquals(RootUiState.Splash, awaitItem())
            assertEquals(RootUiState.Main(username = null), awaitItem())
        }
    }

    @Test
    fun loggingOutReturnsToLogin() = runTest(dispatcher) {
        val viewModel = RootViewModel(sessionManager(storeWithSessionFor("kasia")), SavedStateHandle())
        viewModel.uiState.test {
            awaitItem()
            assertEquals(RootUiState.Main(username = "kasia"), awaitItem())
            viewModel.logout()

            assertEquals(RootUiState.Login(sessionExpired = false, fromGuest = false), awaitItem())
        }
    }

    @Test
    fun theMessagingCleanupRunsWhileTheSessionIsStillThereAndBeforeTheLogout() = runTest(dispatcher) {
        val manager = sessionManager(storeWithSessionFor("kasia"))
        var stateWhenCleaning: pl.hejtownik.core.auth.SessionState? = null
        val viewModel = RootViewModel(manager, SavedStateHandle(), beforeLogout = { stateWhenCleaning = manager.state.value })
        viewModel.uiState.test {
            awaitItem()
            assertEquals(RootUiState.Main(username = "kasia"), awaitItem())
            viewModel.logout()
            assertEquals(RootUiState.Login(sessionExpired = false, fromGuest = false), awaitItem())
        }
        assert(stateWhenCleaning is pl.hejtownik.core.auth.SessionState.LoggedIn) { "the cleanup ran before the session was cleared: $stateWhenCleaning" }
    }

    @Test
    fun aCleanupThatFailsNeverKeepsThePersonLoggedIn() = runTest(dispatcher) {
        val viewModel = RootViewModel(sessionManager(storeWithSessionFor("kasia")), SavedStateHandle(), beforeLogout = { throw IllegalStateException("work manager is down") })
        viewModel.uiState.test {
            awaitItem()
            assertEquals(RootUiState.Main(username = "kasia"), awaitItem())
            viewModel.logout()
            assertEquals(RootUiState.Login(sessionExpired = false, fromGuest = false), awaitItem())
        }
    }

    @Test
    fun aLoggedInUserIsNeverShownAsGuest() = runTest(dispatcher) {
        val handle = SavedStateHandle().apply { set(RootViewModel.KEY_GUEST, true) }
        val viewModel = RootViewModel(sessionManager(storeWithSessionFor("kasia")), handle)
        viewModel.uiState.test {
            awaitItem()
            assertEquals(RootUiState.Main(username = "kasia"), awaitItem())
        }
    }

    @Test
    fun anInvoluntaryLogoutExplainsItselfOnTheLoginState() = runTest(dispatcher) {

        val store = storeWithSessionFor("kasia", expiresAtEpochMillis = 1L).also { it.savePassword("fake-password") }
        val manager = sessionManager(store, strategy = WrongPassword)
        val viewModel = RootViewModel(manager, SavedStateHandle())
        viewModel.uiState.test {
            assertEquals(RootUiState.Splash, awaitItem())
            assertEquals(RootUiState.Main(username = "kasia"), awaitItem())
            manager.accessToken()
            assertEquals(RootUiState.Login(sessionExpired = true), awaitItem())
        }
    }

    @Test
    fun anExpiredSessionWithNoStoredPasswordExplainsItselfToo() = runTest(dispatcher) {

        val manager = sessionManager(storeWithSessionFor("kasia"))
        val viewModel = RootViewModel(manager, SavedStateHandle())
        viewModel.uiState.test {
            assertEquals(RootUiState.Splash, awaitItem())
            assertEquals(RootUiState.Main(username = "kasia"), awaitItem())
            manager.refreshAfterUnauthorized("fake-token")
            assertEquals(RootUiState.Login(sessionExpired = true), awaitItem())
        }
    }

    @Test
    fun startingWithoutASessionIsNotAnExpiry() = runTest(dispatcher) {
        val viewModel = RootViewModel(sessionManager(), SavedStateHandle())
        viewModel.uiState.test {
            assertEquals(RootUiState.Splash, awaitItem())
            assertEquals(RootUiState.Login(sessionExpired = false), awaitItem())
            expectNoEvents()
        }
    }

    @Test
    fun browsingAsAGuestDismissesTheExpiryNoticeForGood() = runTest(dispatcher) {

        val manager = sessionManager(storeWithSessionFor("kasia"))
        val viewModel = RootViewModel(manager, SavedStateHandle())
        viewModel.uiState.test {
            awaitItem()
            awaitItem()
            manager.refreshAfterUnauthorized("fake-token")
            assertEquals(RootUiState.Login(sessionExpired = true), awaitItem())
            viewModel.browseAsGuest()
            assertEquals(RootUiState.Main(username = null), awaitItem())
            viewModel.showLogin()
            assertEquals(RootUiState.Login(sessionExpired = false, fromGuest = true), awaitItem())
        }
    }

    @Test
    fun theExpiryNoticeSurvivesProcessDeath() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val manager = sessionManager(storeWithSessionFor("kasia"))
        RootViewModel(manager, handle).uiState.test {
            awaitItem()
            awaitItem()
            manager.refreshAfterUnauthorized("fake-token")
            assertEquals(RootUiState.Login(sessionExpired = true), awaitItem())
        }

        RootViewModel(sessionManager(), handle).uiState.test {
            assertEquals(RootUiState.Splash, awaitItem())
            assertEquals(RootUiState.Login(sessionExpired = true), awaitItem())
        }
    }

    @Test
    fun aGuestFlagLeftOverFromBeforeALoginDoesNotHideALaterExpiry() = runTest(dispatcher) {

        val handle = SavedStateHandle().apply { set(RootViewModel.KEY_GUEST, true) }
        val manager = sessionManager(storeWithSessionFor("kasia"))
        val viewModel = RootViewModel(manager, handle)
        viewModel.uiState.test {
            assertEquals(RootUiState.Splash, awaitItem())
            assertEquals(RootUiState.Main(username = "kasia"), awaitItem())
            runCurrent()
            assertEquals(false, handle.get<Boolean>(RootViewModel.KEY_GUEST), "a logged-in session ends guest browsing")
            manager.refreshAfterUnauthorized("fake-token")
            assertEquals(RootUiState.Login(sessionExpired = true), awaitItem())
        }
    }

    @Test
    fun aLoginFromTheGuestShellLandsInTheMainShellAsTheUser() = runTest(dispatcher) {
        val manager = sessionManager(strategy = AcceptLogin)
        val handle = SavedStateHandle()
        val viewModel = RootViewModel(manager, handle)
        viewModel.uiState.test {
            awaitItem()
            awaitItem()
            viewModel.browseAsGuest()
            assertEquals(RootUiState.Main(username = null), awaitItem())
            viewModel.showLogin()
            assertEquals(RootUiState.Login(fromGuest = true), awaitItem())
            manager.login(madeUpCredentials)
            assertEquals(RootUiState.Main(username = "kasia"), awaitItem())
            runCurrent()
            assertEquals(false, handle.get<Boolean>(RootViewModel.KEY_GUEST))
            assertEquals(false, handle.get<Boolean>(RootViewModel.KEY_LOGIN_FROM_GUEST), "nobody is going back to the guest shell any more")
        }
    }

    @Test
    fun afterANewLoginAnotherExpiryIsExplainedAgain() = runTest(dispatcher) {
        val strategy = SwitchableLogin(accepting = false)
        val manager = sessionManager(storeWithSessionFor("kasia"), strategy)
        val viewModel = RootViewModel(manager, SavedStateHandle())
        viewModel.uiState.test {
            awaitItem()
            awaitItem()
            manager.refreshAfterUnauthorized("fake-token")
            assertEquals(RootUiState.Login(sessionExpired = true), awaitItem())
            viewModel.browseAsGuest()
            assertEquals(RootUiState.Main(username = null), awaitItem())
            viewModel.showLogin()
            assertEquals(RootUiState.Login(fromGuest = true), awaitItem())
            strategy.accepting = true
            manager.login(madeUpCredentials)
            assertEquals(RootUiState.Main(username = "kasia"), awaitItem())

            manager.refreshAfterUnauthorized("fake-token")
            assertEquals(RootUiState.Login(sessionExpired = true), awaitItem())
        }
    }

    private companion object {

        const val FAR_FUTURE = 4_102_444_800_000L
    }
}
