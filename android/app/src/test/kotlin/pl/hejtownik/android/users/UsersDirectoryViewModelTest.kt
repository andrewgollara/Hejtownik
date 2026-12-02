package pl.hejtownik.android.users

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.feed.FeedError
import pl.hejtownik.android.feed.FeedLoadState
import pl.hejtownik.android.profile.FakeUserRepository
import pl.hejtownik.android.useractions.BlockedUsersStore
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.Embedded
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.model.UserProfile
import pl.hejtownik.core.repo.UserRepository
import pl.hejtownik.core.repo.UserSort
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class UsersDirectoryViewModelTest {

    private data class Call(val sort: UserSort, val ascending: Boolean, val query: String?, val page: Int, val pageSize: Int)

    private class ScriptedUsers(private val rest: FakeUserRepository = FakeUserRepository()) : UserRepository by rest {
        val pages = mutableMapOf<Int, List<String>>()
        val calls = mutableListOf<Call>()
        var failure: ApiError? = null
        var gate: CompletableDeferred<Unit>? = null

        override suspend fun users(sort: UserSort, ascending: Boolean, query: String?, page: Int, pageSize: Int): ApiResult<Page<UserProfile>> {
            calls += Call(sort, ascending, query, page, pageSize)
            val failed = failure
            val answer = pages[page]
            gate?.await()
            failed?.let { return ApiResult.Err(it) }
            answer ?: return ApiResult.Err(ApiError.NotFound)
            return ApiResult.Ok(Page(page = page, limit = pageSize, pages = 1000, total = 1000, embedded = Embedded(answer.map { UserProfile(username = it) })))
        }
    }

    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun names(prefix: String, count: Int = UsersDirectoryViewModel.PAGE_SIZE) = List(count) { "$prefix$it" }

    private fun viewModel(
        users: ScriptedUsers,
        handle: SavedStateHandle = SavedStateHandle(),
        blocked: BlockedUsersStore = BlockedUsersStore(),
    ) = UsersDirectoryViewModel(users = users, savedState = handle, blocked = blocked)

    private val UsersDirectoryViewModel.current get() = state.value

    @Test
    fun itOpensOnTheMostFollowedFirstPageAndAsksForNothingElse() = runTest(dispatcher) {
        val users = ScriptedUsers().apply { pages[1] = names("a") }
        val vm = viewModel(users)
        advanceUntilIdle()
        assertEquals(listOf(Call(UserSort.Followers, false, null, 1, UsersDirectoryViewModel.PAGE_SIZE)), users.calls)
        assertEquals(FeedLoadState.Content, vm.current.loadState)
        assertEquals(UsersDirectoryViewModel.PAGE_SIZE, vm.current.users.size)
        assertEquals(1, vm.current.page)
        assertTrue(vm.current.hasNext && !vm.current.hasPrevious)
    }

    @Test
    fun nextAndPreviousMoveByOnePageAndShowThatPageOnly() = runTest(dispatcher) {
        val users = ScriptedUsers().apply { pages[1] = names("a"); pages[2] = names("b"); pages[3] = names("c", 3) }
        val vm = viewModel(users)
        advanceUntilIdle()
        vm.next()
        advanceUntilIdle()
        assertEquals(2, vm.current.page)
        assertEquals("b0", vm.current.users.first().username, "a real page: the first page's people are gone, not appended")
        assertTrue(vm.current.hasPrevious)
        vm.next()
        advanceUntilIdle()
        assertEquals(3, vm.current.page)
        assertFalse(vm.current.hasNext, "a short page is the last one")
        assertEquals(3, vm.current.users.size)
        vm.previous()
        advanceUntilIdle()
        assertEquals(2, vm.current.page)
        assertEquals("b0", vm.current.users.first().username)
        vm.previous()
        vm.previous()
        advanceUntilIdle()
        assertEquals(1, vm.current.page, "there is no page 0")
    }

    @Test
    fun aNotFoundPageAfterTheFirstIsTheEndOfTheListNotAFailure() = runTest(dispatcher) {

        val users = ScriptedUsers().apply { pages[1] = names("a"); pages[2] = names("b") }
        val vm = viewModel(users)
        advanceUntilIdle()
        vm.next()
        advanceUntilIdle()
        vm.next()
        advanceUntilIdle()
        assertEquals(2, vm.current.page, "stays where the people are")
        assertEquals("b0", vm.current.users.first().username)
        assertFalse(vm.current.hasNext)
        assertEquals(FeedLoadState.Content, vm.current.loadState)
        assertNull(vm.current.pageError)
        val before = users.calls.size
        vm.next()
        advanceUntilIdle()
        assertEquals(before, users.calls.size, "the known end is not asked for again")
    }

    @Test
    fun aRestoredPageThatIsNotFoundFallsBackToPageOne() = runTest(dispatcher) {

        val users = ScriptedUsers().apply { pages[1] = names("a") }
        val vm = viewModel(users, SavedStateHandle(mapOf("users_page" to 11)))
        advanceUntilIdle()
        assertEquals(listOf(11, 1), users.calls.map { it.page })
        assertEquals(1, vm.current.page)
        assertEquals(FeedLoadState.Content, vm.current.loadState)
        assertEquals("a0", vm.current.users.first().username)
    }

    @Test
    fun theThousandResultCapEndsTheListWithoutARequest() = runTest(dispatcher) {
        val users = ScriptedUsers()
        val last = UsersDirectoryViewModel.MAX_RESULTS / UsersDirectoryViewModel.PAGE_SIZE
        users.pages[last] = names("z")
        val handle = SavedStateHandle(mapOf("users_page" to last))
        val vm = viewModel(users, handle)
        advanceUntilIdle()
        assertEquals(last, vm.current.page)
        assertFalse(vm.current.hasNext, "the site shows the first 1000 only")
    }

    @Test
    fun changingTheSortStartsOverFromPageOneWithTheNaturalDirection() = runTest(dispatcher) {
        val users = ScriptedUsers().apply { pages[1] = names("a"); pages[2] = names("b") }
        val vm = viewModel(users)
        advanceUntilIdle()
        vm.next()
        advanceUntilIdle()
        vm.setSort(UserSort.Name)
        advanceUntilIdle()
        assertEquals(Call(UserSort.Name, true, null, 1, UsersDirectoryViewModel.PAGE_SIZE), users.calls.last(), "by name: A to Z first")
        assertEquals(1, vm.current.page)
        vm.setSort(UserSort.Followers)
        advanceUntilIdle()
        assertEquals(Call(UserSort.Followers, false, null, 1, UsersDirectoryViewModel.PAGE_SIZE), users.calls.last())
    }

    @Test
    fun theDirectionCanBeFlippedAndAnUnchangedChoiceAsksForNothing() = runTest(dispatcher) {
        val users = ScriptedUsers().apply { pages[1] = names("a") }
        val vm = viewModel(users)
        advanceUntilIdle()
        vm.setSort(UserSort.Followers)
        vm.setAscending(false)
        advanceUntilIdle()
        assertEquals(1, users.calls.size)
        vm.setAscending(true)
        advanceUntilIdle()
        assertEquals(Call(UserSort.Followers, true, null, 1, UsersDirectoryViewModel.PAGE_SIZE), users.calls.last())
    }

    @Test
    fun theNameFilterWaitsForTheTypingToStopAndStartsOverFromPageOne() = runTest(dispatcher) {
        val users = ScriptedUsers().apply { pages[1] = names("a"); pages[2] = names("b") }
        val vm = viewModel(users)
        advanceUntilIdle()
        vm.next()
        advanceUntilIdle()
        val before = users.calls.size
        vm.setQuery("k")
        vm.setQuery("ka")
        vm.setQuery("kas")
        advanceTimeBy(UsersDirectoryViewModel.DEBOUNCE_MILLIS - 1)
        assertEquals(before, users.calls.size, "nothing is sent on every keystroke")
        advanceUntilIdle()
        assertEquals(before + 1, users.calls.size)
        assertEquals(Call(UserSort.Followers, false, "kas", 1, UsersDirectoryViewModel.PAGE_SIZE), users.calls.last())
        assertEquals(1, vm.current.page)
    }

    @Test
    fun aBlankFilterIsNotSentAndClearsTheFilter() = runTest(dispatcher) {
        val users = ScriptedUsers().apply { pages[1] = names("a") }
        val vm = viewModel(users)
        advanceUntilIdle()
        vm.setQuery("kas")
        advanceUntilIdle()
        vm.setQuery("   ")
        advanceUntilIdle()
        assertNull(users.calls.last().query)
    }

    @Test
    fun aFilterWithNobodyIsAnEmptyList() = runTest(dispatcher) {
        val users = ScriptedUsers().apply { pages[1] = emptyList() }
        val vm = viewModel(users)
        advanceUntilIdle()
        assertEquals(FeedLoadState.Empty, vm.current.loadState)
        assertFalse(vm.current.hasNext)
    }

    @Test
    fun aFailureOfTheFirstPageIsAnErrorStateAndRetryAsksAgain() = runTest(dispatcher) {
        val users = ScriptedUsers().apply { pages[1] = names("a"); failure = ApiError.Network(java.io.IOException("offline")) }
        val vm = viewModel(users)
        advanceUntilIdle()
        assertEquals(FeedLoadState.Error(FeedError.Network), vm.current.loadState)
        users.failure = null
        vm.retry()
        advanceUntilIdle()
        assertEquals(FeedLoadState.Content, vm.current.loadState)
    }

    @Test
    fun aFailureOfAnotherPageKeepsThePeopleOnScreenAndRetryAsksForThatPage() = runTest(dispatcher) {
        val users = ScriptedUsers().apply { pages[1] = names("a"); pages[2] = names("b") }
        val vm = viewModel(users)
        advanceUntilIdle()
        users.failure = ApiError.Network(java.io.IOException("offline"))
        vm.next()
        advanceUntilIdle()
        assertEquals(1, vm.current.page, "the page the people belong to")
        assertEquals("a0", vm.current.users.first().username)
        assertEquals(FeedError.Network, vm.current.pageError)
        users.failure = null
        vm.retry()
        advanceUntilIdle()
        assertEquals(2, vm.current.page)
        assertNull(vm.current.pageError)
        assertEquals("b0", vm.current.users.first().username)
    }

    @Test
    fun anAnswerToAnOlderRequestNeverReplacesANewerOne() = runTest(dispatcher) {
        val users = ScriptedUsers().apply { pages[1] = names("a") }
        val vm = viewModel(users)
        advanceUntilIdle()
        val gate = CompletableDeferred<Unit>()
        users.gate = gate
        users.pages[2] = names("slow")
        vm.next()
        advanceUntilIdle()
        users.gate = null
        vm.setSort(UserSort.Name)
        advanceUntilIdle()
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(1, vm.current.page)
        assertEquals("a0", vm.current.users.first().username)
        assertEquals(UserSort.Name, vm.current.sort)
    }

    @Test
    fun theChoiceAndThePageSurviveProcessDeath() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val first = ScriptedUsers().apply { pages[1] = names("a"); pages[2] = names("b") }
        val before = viewModel(first, handle)
        advanceUntilIdle()
        before.setSort(UserSort.Name)
        before.setAscending(false)
        advanceUntilIdle()
        before.next()
        advanceUntilIdle()
        val second = ScriptedUsers().apply { pages[2] = names("b") }
        val restored = viewModel(second, handle)
        advanceUntilIdle()
        assertEquals(UserSort.Name, restored.current.sort)
        assertFalse(restored.current.ascending)
        assertEquals(2, restored.current.page)
        assertEquals(listOf(Call(UserSort.Name, false, null, 2, UsersDirectoryViewModel.PAGE_SIZE)), second.calls)
    }

    @Test
    fun peopleTheViewerBlockedAreNotListed() = runTest(dispatcher) {
        val blocked = BlockedUsersStore().apply { set("a1", true) }
        val users = ScriptedUsers().apply { pages[1] = names("a", 3) }
        val vm = viewModel(users, blocked = blocked)
        advanceUntilIdle()
        assertEquals(listOf("a0", "a2"), vm.current.users.map { it.username })
        assertIs<FeedLoadState.Content>(vm.current.loadState)
    }
}
