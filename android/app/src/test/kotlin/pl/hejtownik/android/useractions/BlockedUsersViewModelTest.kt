package pl.hejtownik.android.useractions

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.detail.guestSession
import pl.hejtownik.android.detail.loggedInSession
import pl.hejtownik.android.feed.FeedError
import pl.hejtownik.android.interact.FailureReason
import pl.hejtownik.android.interact.Relation
import pl.hejtownik.android.interact.RelationSubject
import pl.hejtownik.android.interact.SnackbarController
import pl.hejtownik.android.interact.SnackbarText
import pl.hejtownik.android.interact.WriteKind
import pl.hejtownik.android.profile.FakeUserRepository
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.Embedded
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.model.BlockEntry
import pl.hejtownik.core.model.UserSummary
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class BlockedUsersViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val users = FakeUserRepository()
    private val viewer = ViewerStore().also { it.set("kasia") }
    private val blocked = BlockedUsersStore()
    private val messages = SnackbarController()
    private var logins = 0

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(session: SessionManager) = BlockedUsersViewModel(users, session, viewer, blocked, messages)

    private fun entry(blockedName: String?, blocker: String = "kasia") = BlockEntry(
        blocker = UserSummary(username = blocker),
        blocked = blockedName?.let { UserSummary(username = it) },
    )

    private fun page(vararg entries: BlockEntry, number: Int = 1, hasNext: Boolean = false) =
        ApiResult.Ok(Page(page = number, limit = 50, pages = if (hasNext) number + 1 else number, total = entries.size, embedded = Embedded(entries.toList())))

    @Test
    fun aGuestSeesTheLoginHintAndNothingIsAsked() = runTest(dispatcher) {
        val vm = viewModel(guestSession(dispatcher))
        advanceUntilIdle()
        assertEquals(BlockedListState.LoggedOut, vm.state.value)
        assertTrue(users.calls.isEmpty())
    }

    @Test
    fun theListShowsTheBlockedUsersOfTheViewer() = runTest(dispatcher) {
        users.blockedPages[1] = page(entry("troll"), entry("spamer"))
        val vm = viewModel(loggedInSession(dispatcher))
        assertEquals(BlockedListState.Loading, vm.state.value)
        advanceUntilIdle()
        val content = assertIs<BlockedListState.Content>(vm.state.value)
        assertEquals(listOf("troll", "spamer"), content.users.map { it.username })
        assertFalse(content.hasMore)
        assertEquals(listOf("blocked:kasia:1"), users.calls)
        assertTrue(blocked.isBlocked("TROLL"), "the store learns the list")
    }

    @Test
    fun theViewersNameIsAskedOfTheAccountWhenTheShellDoesNotKnowItYet() = runTest(dispatcher) {
        val unknown = ViewerStore()
        users.account = ApiResult.Ok(pl.hejtownik.core.model.Account(username = "kasia"))
        users.blockedPages[1] = page(entry("troll"))
        val vm = BlockedUsersViewModel(users, loggedInSession(dispatcher), unknown, blocked, messages)
        advanceUntilIdle()
        assertIs<BlockedListState.Content>(vm.state.value)
        assertEquals(listOf("me", "blocked:kasia:1"), users.calls)
    }

    @Test
    fun anEmptyListIsAnEmptyContentNotAnError() = runTest(dispatcher) {
        users.blockedPages[1] = page()
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(emptyList(), assertIs<BlockedListState.Content>(vm.state.value).users)
    }

    @Test
    fun theViewersOwnNameIsNeverListedAndAListOfOnlyThatIsUnreadable() = runTest(dispatcher) {

        users.blockedPages[1] = page(entry(blockedName = null, blocker = "kasia"), entry(blockedName = null, blocker = "Kasia"))
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(BlockedListState.Unreadable, vm.state.value)
    }

    @Test
    fun aLineThatNamesOnlyABlockerIsNotListedAsABlockedUser() = runTest(dispatcher) {
        users.blockedPages[1] = page(entry(blockedName = null, blocker = "ktos"))
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()

        assertEquals(BlockedListState.Unreadable, vm.state.value)
    }

    @Test
    fun aFailureIsShownWithARetry() = runTest(dispatcher) {
        users.blockedPages[1] = ApiResult.Err(ApiError.Server(500))
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(BlockedListState.Failed(FeedError.Server), vm.state.value)
        users.blockedPages[1] = page(entry("troll"))
        vm.retry()
        advanceUntilIdle()
        assertIs<BlockedListState.Content>(vm.state.value)
    }

    @Test
    fun furtherPagesAreAskedForOnDemandAndNobodyIsListedTwice() = runTest(dispatcher) {
        users.blockedPages[1] = page(entry("a"), entry("b"), hasNext = true)
        users.blockedPages[2] = page(entry("b"), entry("c"), number = 2)
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertTrue(assertIs<BlockedListState.Content>(vm.state.value).hasMore)
        vm.loadMore()
        advanceUntilIdle()
        val content = assertIs<BlockedListState.Content>(vm.state.value)
        assertEquals(listOf("a", "b", "c"), content.users.map { it.username })
        assertFalse(content.hasMore)
        assertEquals(listOf("blocked:kasia:1", "blocked:kasia:2"), users.calls)
    }

    @Test
    fun unblockingRemovesTheLineAndSaysSo() = runTest(dispatcher) {
        users.blockedPages[1] = page(entry("troll"), entry("spamer"))
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.unblock("troll") { logins++ }
        advanceUntilIdle()
        assertEquals(listOf("spamer"), assertIs<BlockedListState.Content>(vm.state.value).users.map { it.username })
        assertTrue("unblock:troll" in users.calls)
        assertFalse(blocked.isBlocked("troll"))
        assertTrue(blocked.isBlocked("spamer"))
        val text = assertIs<SnackbarText.RelationChanged>(messages.current.value?.text)
        assertEquals(RelationSubject.User, text.subject)
        assertEquals(Relation.Block, text.relation)
        assertFalse(text.added)
        assertEquals("troll", text.name)
    }

    @Test
    fun aDoubleTapOnUnblockSendsOneRequest() = runTest(dispatcher) {
        users.blockedPages[1] = page(entry("troll"))
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.unblock("troll") { logins++ }
        vm.unblock("troll") { logins++ }
        advanceUntilIdle()
        assertEquals(1, users.calls.count { it == "unblock:troll" })
    }

    @Test
    fun aFailedUnblockKeepsTheLineAndRaisesTheFailureSnackbar() = runTest(dispatcher) {
        users.blockedPages[1] = page(entry("troll"))
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        users.writeResult = ApiResult.Err(ApiError.Network(RuntimeException("x")))
        vm.unblock("troll") { logins++ }
        advanceUntilIdle()
        val content = assertIs<BlockedListState.Content>(vm.state.value)
        assertEquals(listOf("troll"), content.users.map { it.username })
        assertFalse(content.users.single().busy, "the button is back")
        assertTrue(blocked.isBlocked("troll"))
        val text = assertIs<SnackbarText.WriteFailed>(messages.current.value?.text)
        assertEquals(WriteKind.UnblockUser, text.what)
        assertEquals(FailureReason.Network, text.reason)
    }

    @Test
    fun aMissingBlockCountsAsUnblocked() = runTest(dispatcher) {
        users.blockedPages[1] = page(entry("troll"))
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        users.writeResult = ApiResult.Err(ApiError.NotFound)
        vm.unblock("troll") { logins++ }
        advanceUntilIdle()
        assertEquals(emptyList(), assertIs<BlockedListState.Content>(vm.state.value).users)
    }

    @Test
    fun anEndedSessionOpensTheLogin() = runTest(dispatcher) {
        users.blockedPages[1] = page(entry("troll"))
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        users.writeResult = ApiResult.Err(ApiError.Unauthorized)
        vm.unblock("troll") { logins++ }
        advanceUntilIdle()
        assertEquals(1, logins)
        assertEquals(listOf("troll"), assertIs<BlockedListState.Content>(vm.state.value).users.map { it.username })
    }
}
