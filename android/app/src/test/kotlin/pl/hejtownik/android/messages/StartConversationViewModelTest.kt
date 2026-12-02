package pl.hejtownik.android.messages

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.detail.guestSession
import pl.hejtownik.android.detail.loggedInSession
import pl.hejtownik.android.feed.FeedLoadState
import pl.hejtownik.android.profile.FakeUserRepository
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.android.profile.testUserProfile
import pl.hejtownik.android.useractions.BlockedUsersStore
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.Embedded
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.model.MessagingAccess
import pl.hejtownik.core.model.UserProfile
import pl.hejtownik.core.repo.MessagingProblem
import pl.hejtownik.core.repo.UserRepository
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class StartConversationViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val clock = TestClock()
    private val repo = FakeConversationRepository(clock)
    private val access = MessagingAccessStore(clock)
    private val viewer = ViewerStore().apply { set("kasia") }

    private fun starter(session: SessionManager) = ConversationStarter(repo, session, viewer, access, clock)

    private val requests = StartRequests()

    private fun viewModel(session: SessionManager, username: String = "anna_test", tapped: Boolean = true): StartConversationViewModel {
        if (tapped) requests.request(username)
        return StartConversationViewModel(username, starter(session), requests)
    }

    private fun verified() {
        access.bind("kasia")
        access.set("kasia", MessagingAccess.Verified)
    }

    @Test
    fun anExistingConversationWithThatPersonIsOpenedNotDuplicated() = runTest(dispatcher) {
        verified()
        repo.active += conversation("c1", with = "bartek_test")
        repo.active += conversation("c2", with = "Anna_Test")
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(StartPhase.Opened("c2"), vm.state.value.phase)
        assertEquals(listOf("list:active:anna_test:0"), repo.calls, "found by the search: no scan, no start request")
    }

    @Test
    fun aNewConversationIsStartedWhenThereIsNoneAndItsUuidIsOpened() = runTest(dispatcher) {
        verified()
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(listOf("list:active:anna_test:0", "list:archived:anna_test:0", "list:active::0", "start:anna_test"), repo.calls)
        assertEquals(StartPhase.Opened("new-conversation"), vm.state.value.phase)
    }

    @Test
    fun anArchivedConversationWithThatPersonIsOpenedToBeRestoredNotDuplicated() = runTest(dispatcher) {
        verified()
        repo.archived += conversation("old", with = "anna_test", status = pl.hejtownik.core.model.ConversationStatus.Archived)
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(StartPhase.Opened("old"), vm.state.value.phase)
        assertEquals(listOf("list:active:anna_test:0", "list:archived:anna_test:0"), repo.calls)
    }

    @Test
    fun aConversationBeyondTheFirstFiftyIsFoundBySearchingForThePerson() = runTest(dispatcher) {
        verified()
        repo.active += List(60) { conversation("c$it", with = if (it == 55) "anna_test" else "u$it") }
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(StartPhase.Opened("c55"), vm.state.value.phase)
        assertEquals(emptyList(), repo.calls.filter { it.startsWith("start:") })
    }

    @Test
    fun aServerThatIgnoresTheQueryStillGetsItsFirstFiftyScannedAndNothingIsStartedTwice() = runTest(dispatcher) {
        verified()
        repo.ignoreQuery = true
        repo.active += List(60) { conversation("c$it", with = if (it == 55) "anna_test" else "u$it") }
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()

        assertEquals(StartPhase.Opened("new-conversation"), vm.state.value.phase)
        assertEquals(listOf("list:active:anna_test:0", "list:archived:anna_test:0", "list:active::0", "start:anna_test"), repo.calls)
    }

    @Test
    fun aRestoredScreenSendsNothingUntilThePersonTapsAgain() = runTest(dispatcher) {
        verified()
        val vm = viewModel(loggedInSession(dispatcher), tapped = false)
        advanceUntilIdle()
        assertEquals(StartPhase.NeedsTap, vm.state.value.phase)
        assertEquals(emptyList(), repo.calls, "no probe, no list, no POST /conversations without a tap")
        vm.retry()
        advanceUntilIdle()
        assertEquals(StartPhase.Opened("new-conversation"), vm.state.value.phase)
    }

    @Test
    fun aTapIsConsumedOnceSoTheSameScreenRecreatedWithoutATapWaits() = runTest(dispatcher) {
        verified()
        viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        val again = viewModel(loggedInSession(dispatcher), tapped = false)
        advanceUntilIdle()
        assertEquals(StartPhase.NeedsTap, again.state.value.phase)
        assertEquals(1, repo.calls.count { it.startsWith("start:") })
    }

    @Test
    fun aConversationIdThatIsNoPlainIdIsAFailureNotASpinnerThatWaitsForNothing() = runTest(dispatcher) {
        verified()
        repo.startResult = ApiResult.Ok("not a/plain id")
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(StartPhase.Failed(MessagingProblem.Unavailable), vm.state.value.phase)
        repo.active += conversation("../x", with = "bartek_test")
        val other = viewModel(loggedInSession(dispatcher), username = "bartek_test")
        advanceUntilIdle()
        assertEquals(StartPhase.Failed(MessagingProblem.Unavailable), other.state.value.phase)
    }

    @Test
    fun theFirstUseProbesTheAccessFirstFromThisUserAction() = runTest(dispatcher) {
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(listOf("checkAccess", "list:active:anna_test:0", "list:archived:anna_test:0", "list:active::0", "start:anna_test"), repo.calls)
        assertEquals(MessagingAccess.Verified, access.access.value)
        assertIs<StartPhase.Opened>(vm.state.value.phase)
    }

    @Test
    fun anAccountWithoutAccessOpensNothingAndStartsNothing() = runTest(dispatcher) {
        repo.access = ApiResult.Ok(MessagingAccess.NoAccess(clock.now()))
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(listOf("checkAccess"), repo.calls)
        assertEquals(StartPhase.NoAccess, vm.state.value.phase)
    }

    @Test
    fun aGuestIsSentToTheLoginWithoutAnyRequest() = runTest(dispatcher) {
        val vm = viewModel(guestSession(dispatcher))
        advanceUntilIdle()
        assertEquals(StartPhase.NeedsLogin, vm.state.value.phase)
        assertEquals(emptyList(), repo.calls)
    }

    @Test
    fun oneselfAndANameThatIsNoUsernameAreRefusedBeforeAnyRequest() = runTest(dispatcher) {
        verified()
        val self = viewModel(loggedInSession(dispatcher), username = "KASIA")
        advanceUntilIdle()
        assertEquals(StartPhase.Self, self.state.value.phase)
        val odd = viewModel(loggedInSession(dispatcher), username = "../x")
        advanceUntilIdle()
        assertEquals(StartPhase.Failed(MessagingProblem.Invalid("")), odd.state.value.phase)
        assertEquals(emptyList(), repo.calls)
    }

    @Test
    fun aRefusalOrALostConnectionIsShownAndRetryTriesAgain() = runTest(dispatcher) {
        verified()
        repo.startResult = ApiResult.Err(ApiError.Forbidden)
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(StartPhase.Failed(MessagingProblem.NotAllowed), vm.state.value.phase)

        repo.startResult = ApiResult.Ok("fresh")
        vm.retry()
        advanceUntilIdle()
        assertEquals(StartPhase.Opened("fresh"), vm.state.value.phase)
    }

    @Test
    fun aTapWhileOneIsInFlightStartsOnlyOne() = runTest(dispatcher) {
        verified()
        repo.listGate = CompletableDeferred()
        val vm = viewModel(loggedInSession(dispatcher))
        runCurrent()
        vm.retry()
        vm.retry()
        repo.listGate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(1, repo.calls.count { it.startsWith("start:") })
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class NewConversationViewModelTest {

    private class ScriptedUsers(private val rest: FakeUserRepository = FakeUserRepository()) : UserRepository by rest {
        val pages = mutableMapOf<String, List<UserProfile>>()
        val calls = mutableListOf<String>()

        override suspend fun users(sort: pl.hejtownik.core.repo.UserSort, ascending: Boolean, query: String?, page: Int, pageSize: Int): pl.hejtownik.core.api.ApiResult<pl.hejtownik.core.api.Page<pl.hejtownik.core.model.UserProfile>> =
            pl.hejtownik.core.api.ApiResult.Err(pl.hejtownik.core.api.ApiError.NotFound)

        override suspend fun search(query: String, page: Int, pageSize: Int): ApiResult<Page<UserProfile>> {
            calls += query
            return ApiResult.Ok(Page(page = page, limit = pageSize, pages = 1, total = 1, embedded = Embedded(pages[query].orEmpty())))
        }
    }

    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val users = ScriptedUsers()
    private val blocked = BlockedUsersStore()
    private val viewer = ViewerStore().apply { set("kasia") }

    private suspend fun viewModel(session: SessionManager? = null) =
        NewConversationViewModel(users = users, sessionManager = session ?: loggedInSession(dispatcher), viewer = viewer, blocked = blocked)

    @Test
    fun typingSearchesAfterAPauseAndNeverOffersOneselfOrABlockedPerson() = runTest(dispatcher) {
        users.pages["an"] = listOf("anna_test", "kasia", "antek_test").map { testUserProfile(username = it) }
        blocked.set("antek_test", true)
        val vm = viewModel()
        vm.setInput("a")
        advanceTimeBy(2_000L)
        runCurrent()
        assertEquals(emptyList(), users.calls, "one character asks for nothing")
        vm.setInput("an")
        advanceTimeBy(399L)
        runCurrent()
        assertEquals(emptyList(), users.calls)
        advanceTimeBy(2L)
        advanceUntilIdle()
        assertEquals(listOf("an"), users.calls)
        assertEquals(FeedLoadState.Content, vm.state.value.users.loadState)
        assertEquals(listOf("anna_test"), vm.state.value.users.items.map { it.username })
    }

    @Test
    fun aClearedBoxEmptiesTheResults() = runTest(dispatcher) {
        users.pages["an"] = listOf(testUserProfile(username = "anna_test"))
        val vm = viewModel()
        vm.setInput("an")
        advanceUntilIdle()
        assertEquals(1, vm.state.value.users.items.size)
        vm.setInput("")
        advanceUntilIdle()
        assertEquals(emptyList(), vm.state.value.users.items)
    }

    @Test
    fun aGuestSearchesForNothing() = runTest(dispatcher) {
        val vm = viewModel(guestSession(dispatcher))
        vm.setInput("anna")
        advanceUntilIdle()
        assertEquals(emptyList(), users.calls)
        assertFalse(vm.state.value.loggedIn)
        assertNull(null)
        assertTrue(vm.state.value.users.items.isEmpty())
    }
}
