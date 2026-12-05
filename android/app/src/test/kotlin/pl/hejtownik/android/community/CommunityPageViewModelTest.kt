package pl.hejtownik.android.community

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.detail.guestSession
import pl.hejtownik.android.detail.loggedInSession
import pl.hejtownik.android.interact.FailureReason
import pl.hejtownik.android.interact.SnackbarController
import pl.hejtownik.android.interact.SnackbarText
import pl.hejtownik.android.interact.WriteKind
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.Embedded
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.model.Community
import pl.hejtownik.core.model.CommunityCategory
import pl.hejtownik.core.model.CommunityMember
import pl.hejtownik.core.model.UserSummary
import pl.hejtownik.core.repo.CommunityRepository
import pl.hejtownik.core.repo.CommunitySort
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class FakeCommunities : CommunityRepository {
    var community: ApiResult<Community> = ApiResult.Ok(Community(name = "Hyde Park", slug = "hydepark", numMembers = 10, numPosts = 5, description = "Opis"))
    var joinResult: ApiResult<Unit> = ApiResult.Ok(Unit)
    var leaveResult: ApiResult<Unit> = ApiResult.Ok(Unit)
    val pages = mutableMapOf<Int, ApiResult<Page<CommunityMember>>>()
    val calls = mutableListOf<String>()

    fun members(vararg rows: Pair<String, String?>, number: Int = 1, hasNext: Boolean = false): ApiResult<Page<CommunityMember>> =
        ApiResult.Ok(Page(page = number, limit = 25, pages = if (hasNext) number + 1 else number, total = 100, embedded = Embedded(rows.map { (name, role) -> CommunityMember(UserSummary(name), role) })))

    override suspend fun communities(query: String?, category: String?, onlyJoined: Boolean, page: Int, pageSize: Int, sort: CommunitySort?): ApiResult<Page<Community>> = ApiResult.Err(ApiError.NotFound)
    override suspend fun community(slug: String): ApiResult<Community> = community.also { calls += "community:$slug" }
    override suspend fun categories(): ApiResult<List<CommunityCategory>> = ApiResult.Err(ApiError.NotFound)
    override suspend fun join(slug: String): ApiResult<Unit> = joinResult.also { calls += "join:$slug" }
    override suspend fun leave(slug: String): ApiResult<Unit> = leaveResult.also { calls += "leave:$slug" }
    override suspend fun members(slug: String, page: Int, pageSize: Int): ApiResult<Page<CommunityMember>> {
        calls += "members:$page"
        return pages[page] ?: members(number = page)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class CommunityPageViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private val repo = FakeCommunities()
    private val messages = SnackbarController()
    private var logins = 0
    private val login: () -> Unit = { logins++ }

    private suspend fun viewModel(member: Boolean = false, session: pl.hejtownik.core.auth.SessionManager? = null): CommunityPageViewModel {
        repo.community = ApiResult.Ok(Community(name = "Hyde Park", slug = "hydepark", numMembers = 10, numPosts = 5, description = " Opis ", isMember = member))
        return CommunityPageViewModel("hydepark", repo, session ?: loggedInSession(dispatcher), messages)
    }

    @Test
    fun theHeaderAndTheFirstPageOfMembersLoadWithRolesAndWithoutAGuestLogin() = runTest(dispatcher) {
        repo.pages[1] = repo.members("ala" to "owner", "ola" to "member", "jan" to "moderator", hasNext = true)
        val viewModel = viewModel(session = guestSession(dispatcher))
        advanceUntilIdle()
        val state = viewModel.state.value
        val header = assertIs<CommunityHeaderState.Content>(state.header).community
        assertEquals("Opis", header.description)
        assertEquals(10, state.memberCount)
        assertEquals(listOf("ala", "ola", "jan"), state.members.rows.map { it.username })
        assertEquals(listOf(MemberRole.Owner, MemberRole.Member, MemberRole.Moderator), state.members.rows.map { it.role })
        assertTrue(state.members.hasMore)
        assertEquals(listOf("community:hydepark", "members:1"), repo.calls)
    }

    @Test
    fun anUnknownCommunityIsNotFoundAndAsksForNoMembers() = runTest(dispatcher) {
        repo.community = ApiResult.Err(ApiError.NotFound)
        val viewModel = CommunityPageViewModel("nope", repo, loggedInSession(dispatcher), messages)
        advanceUntilIdle()
        assertEquals(CommunityHeaderState.NotFound, viewModel.state.value.header)
        assertEquals(listOf("community:nope"), repo.calls)
    }

    @Test
    fun aGuestsJoinOpensTheLoginAndSendsNothing() = runTest(dispatcher) {
        val viewModel = viewModel(session = guestSession(dispatcher))
        advanceUntilIdle()
        viewModel.join(login)
        advanceUntilIdle()
        assertEquals(1, logins)
        assertTrue(repo.calls.none { it.startsWith("join") })
    }

    @Test
    fun joiningIsOneRequestShowsMembershipMovesTheCountAndRefreshesTheMembers() = runTest(dispatcher) {
        val viewModel = viewModel()
        advanceUntilIdle()
        viewModel.join(login)
        viewModel.join(login)
        assertTrue(viewModel.state.value.busy)
        advanceUntilIdle()
        assertEquals(1, repo.calls.count { it == "join:hydepark" })
        assertTrue(viewModel.state.value.joined)
        assertEquals(11, viewModel.state.value.memberCount)
        assertEquals(2, repo.calls.count { it == "members:1" }, "the members are asked for again")
    }

    @Test
    fun aJoinThatIsAlreadyDoneIsNotAFailure() = runTest(dispatcher) {
        val viewModel = viewModel()
        advanceUntilIdle()
        repo.joinResult = ApiResult.Err(ApiError.Conflict)
        viewModel.join(login)
        advanceUntilIdle()
        assertTrue(viewModel.state.value.joined)
        assertNull(messages.current.value)
    }

    @Test
    fun leavingAsksFirstAndSendsOnlyAfterTheConfirmation() = runTest(dispatcher) {
        val viewModel = viewModel(member = true)
        advanceUntilIdle()
        viewModel.confirmLeave(login)
        advanceUntilIdle()
        assertTrue(repo.calls.none { it.startsWith("leave") }, "nothing without the question")
        viewModel.askLeave(login)
        assertTrue(viewModel.state.value.confirmingLeave)
        viewModel.cancelLeave()
        viewModel.confirmLeave(login)
        advanceUntilIdle()
        assertTrue(repo.calls.none { it.startsWith("leave") })
        viewModel.askLeave(login)
        viewModel.confirmLeave(login)
        viewModel.confirmLeave(login)
        advanceUntilIdle()
        assertEquals(1, repo.calls.count { it == "leave:hydepark" })
        assertEquals(false, viewModel.state.value.joined)
        assertEquals(9, viewModel.state.value.memberCount)
    }

    @Test
    fun anOwnerWhoMayNotLeaveGetsASnackbarAndStaysAMember() = runTest(dispatcher) {
        val viewModel = viewModel(member = true)
        advanceUntilIdle()
        repo.leaveResult = ApiResult.Err(ApiError.Forbidden)
        viewModel.askLeave(login)
        viewModel.confirmLeave(login)
        advanceUntilIdle()
        assertTrue(viewModel.state.value.joined)
        assertEquals(0, logins, "a 403 never reaches the login")
        assertEquals(SnackbarText.WriteFailed(WriteKind.LeaveCommunity, FailureReason.Forbidden, "hydepark"), messages.current.value?.text)
    }

    @Test
    fun theNextPageOfMembersIsAppendedWithoutRepeats() = runTest(dispatcher) {
        repo.pages[1] = repo.members("a" to null, "b" to null, hasNext = true)
        repo.pages[2] = repo.members("b" to null, "c" to "admin", number = 2)
        val viewModel = viewModel()
        advanceUntilIdle()
        viewModel.loadMore()
        advanceUntilIdle()
        assertEquals(listOf("a", "b", "c"), viewModel.state.value.members.rows.map { it.username })
        assertEquals(MemberRole.Admin, viewModel.state.value.members.rows.last().role)
        assertEquals(false, viewModel.state.value.members.hasMore)
    }

    @Test
    fun aFailedMembersListIsShownApartFromTheHeader() = runTest(dispatcher) {
        repo.pages[1] = ApiResult.Err(ApiError.Server(500))
        val viewModel = viewModel()
        advanceUntilIdle()
        assertIs<CommunityHeaderState.Content>(viewModel.state.value.header)
        assertTrue(viewModel.state.value.members.error != null)
        repo.pages[1] = repo.members("a" to null)
        viewModel.retry()
        advanceUntilIdle()
        assertEquals(listOf("a"), viewModel.state.value.members.rows.map { it.username })
    }
}
