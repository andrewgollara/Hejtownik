package pl.hejtownik.android.community

import androidx.lifecycle.SavedStateHandle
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
import pl.hejtownik.android.feed.FeedError
import pl.hejtownik.android.settings.InMemoryLocalSettings
import pl.hejtownik.android.settings.LocalSettings
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.Embedded
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.model.Community
import pl.hejtownik.core.model.CommunityCategory
import pl.hejtownik.core.repo.CommunityRepository
import pl.hejtownik.core.repo.CommunitySort
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private data class Ask(val query: String?, val onlyJoined: Boolean, val page: Int, val sort: CommunitySort?)

private class HubCommunities : CommunityRepository {
    val asks = mutableListOf<Ask>()

    val answers = mutableMapOf<Triple<Boolean, String?, Int>, ApiResult<Page<Community>>>()

    fun page(vararg communities: Community, number: Int = 1, hasNext: Boolean = false) =
        ApiResult.Ok(Page(page = number, limit = 20, pages = if (hasNext) number + 1 else number, total = 1000, embedded = Embedded(communities.toList())))

    override suspend fun communities(query: String?, category: String?, onlyJoined: Boolean, page: Int, pageSize: Int, sort: CommunitySort?): ApiResult<Page<Community>> {
        asks += Ask(query, onlyJoined, page, sort)
        return answers[Triple(onlyJoined, query, page)] ?: page(number = page)
    }

    override suspend fun community(slug: String): ApiResult<Community> = ApiResult.Err(ApiError.NotFound)
    override suspend fun categories(): ApiResult<List<CommunityCategory>> = ApiResult.Err(ApiError.NotFound)
    override suspend fun join(slug: String): ApiResult<Unit> = ApiResult.Err(ApiError.NotFound)
    override suspend fun leave(slug: String): ApiResult<Unit> = ApiResult.Err(ApiError.NotFound)
    override suspend fun members(slug: String, page: Int, pageSize: Int) = ApiResult.Err(ApiError.NotFound)
}

@OptIn(ExperimentalCoroutinesApi::class)
class CommunitiesHubViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private val repo = HubCommunities()
    private val settings = InMemoryLocalSettings()

    private fun community(slug: String, members: Int = 10, posts: Int = 5, joined: Boolean = false, description: String? = null) =
        Community(name = slug.replaceFirstChar { it.uppercase() }, slug = slug, numMembers = members, numPosts = posts, isMember = joined, description = description)

    private fun viewModel(session: SessionManager, handle: SavedStateHandle = SavedStateHandle()) = CommunitiesHubViewModel(repo, session, settings, handle)

    private val CommunitiesHubViewModel.allSlugs get() = state.value.all.rows.map { it.slug }
    private val CommunitiesHubViewModel.mineSlugs get() = state.value.mine.rows.map { it.slug }

    @Test
    fun theAllListOpensSortedByMostPostsAndCarriesTheRowFields() = runTest(dispatcher) {
        repo.answers[Triple(false, null, 1)] = repo.page(community("hydepark", members = 5762, posts = 262907, joined = true, description = "  Opis  "), community("memy"))
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(listOf("hydepark", "memy"), vm.allSlugs)
        val row = vm.state.value.all.rows.first()
        assertEquals(CommunityRowUi("hydepark", "Hydepark", "Opis", null, 5762, 262907, true), row)
        assertEquals(CommunitySort.MostPosts, vm.state.value.sort)
        assertEquals(CommunitySort.MostPosts, repo.asks.first { !it.onlyJoined }.sort, "most posts first is what the first request asks for")
        assertFalse(vm.state.value.all.loading)
    }

    @Test
    fun aGuestsMineAsksNothingAndALoginFillsIt() = runTest(dispatcher) {
        repo.answers[Triple(true, null, 1)] = repo.page(community("memy", joined = true))
        val vm = viewModel(guestSession(dispatcher))
        advanceUntilIdle()
        assertFalse(vm.state.value.loggedIn)
        assertTrue(repo.asks.none { it.onlyJoined }, "a guest has no communities of their own: nothing is sent")
        assertTrue(vm.mineSlugs.isEmpty())
        assertFalse(vm.state.value.mine.loading)
    }

    @Test
    fun aLoggedInPersonsMineIsTheJoinedListFromTheServer() = runTest(dispatcher) {
        repo.answers[Triple(true, null, 1)] = repo.page(community("memy", joined = true))
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(listOf("memy"), vm.mineSlugs)
        assertTrue(vm.state.value.mine.rows.single().joined)
        assertTrue(repo.asks.any { it.onlyJoined && it.page == 1 })
    }

    @Test
    fun typingSearchesBothListsAfterTheDebounceAndOnlyTheLastTextIsSent() = runTest(dispatcher) {
        repo.answers[Triple(false, "hy", 1)] = repo.page(community("hydepark"))
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        repo.asks.clear()
        vm.setQuery("h")
        advanceTimeBy(100)
        vm.setQuery("hy")
        advanceTimeBy(CommunitiesHubViewModel.DEBOUNCE_MILLIS - 1)
        runCurrent()
        assertTrue(repo.asks.isEmpty(), "still typing: nothing is sent")
        advanceUntilIdle()
        assertEquals(setOf(false, true), repo.asks.map { it.onlyJoined }.toSet(), "both lists are searched")
        assertTrue(repo.asks.all { it.query == "hy" })
        assertEquals(listOf("hydepark"), vm.allSlugs)
    }

    @Test
    fun aBlankQueryIsNoQueryAndClearingTheFieldReloadsTheFullList() = runTest(dispatcher) {
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.setQuery("  ")
        advanceUntilIdle()
        assertTrue(repo.asks.all { it.query == null }, "blank text is not a search")
        vm.setQuery("a")
        advanceUntilIdle()
        vm.setQuery("")
        advanceUntilIdle()
        assertNull(repo.asks.last().query)
    }

    @Test
    fun anotherSortReloadsFromPageOneAndIsRememberedInTheSettings() = runTest(dispatcher) {
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        repo.asks.clear()
        vm.setSort(CommunitySort.Name)
        advanceUntilIdle()
        assertEquals(CommunitySort.Name, vm.state.value.sort)
        assertEquals(CommunitySort.Name, settings.settings.value.communitySort)
        assertTrue(repo.asks.isNotEmpty() && repo.asks.all { it.sort == CommunitySort.Name && it.page == 1 })

        val again = viewModel(loggedInSession(dispatcher))
        assertEquals(CommunitySort.Name, again.state.value.sort)
        advanceUntilIdle()
    }

    @Test
    fun aRememberedSortIsUsedByTheFirstRequest() = runTest(dispatcher) {
        settings.update { it.copy(communitySort = CommunitySort.MostMembers) }
        viewModel(guestSession(dispatcher))
        advanceUntilIdle()
        assertEquals(CommunitySort.MostMembers, repo.asks.first().sort)
    }

    @Test
    fun theNextPageIsAppendedWithoutRepeatsAndAnEmptyPageEndsTheList() = runTest(dispatcher) {
        repo.answers[Triple(false, null, 1)] = repo.page(community("a"), community("b"), hasNext = true)
        repo.answers[Triple(false, null, 2)] = repo.page(community("b"), community("c"), number = 2, hasNext = true)
        val vm = viewModel(guestSession(dispatcher))
        advanceUntilIdle()
        vm.loadMore()
        advanceUntilIdle()
        assertEquals(listOf("a", "b", "c"), vm.allSlugs)
        assertFalse(vm.state.value.all.endReached)
        vm.loadMore()
        advanceUntilIdle()
        assertTrue(vm.state.value.all.endReached, "page 3 is empty")
        val asked = repo.asks.size
        vm.loadMore()
        advanceUntilIdle()
        assertEquals(asked, repo.asks.size, "nothing is asked past the end")
    }

    @Test
    fun aFailedFirstPageShowsTheErrorAndRetryReloadsIt() = runTest(dispatcher) {
        repo.answers[Triple(false, null, 1)] = ApiResult.Err(ApiError.Network(java.io.IOException("down")))
        val vm = viewModel(guestSession(dispatcher))
        advanceUntilIdle()
        assertEquals(FeedError.Network, vm.state.value.all.error)
        assertTrue(vm.allSlugs.isEmpty())
        repo.answers[Triple(false, null, 1)] = repo.page(community("memy"))
        vm.retry()
        advanceUntilIdle()
        assertNull(vm.state.value.all.error)
        assertEquals(listOf("memy"), vm.allSlugs)
    }

    @Test
    fun theTabAndTheQueryAreKeptInTheSavedState() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val vm = viewModel(loggedInSession(dispatcher), handle)
        advanceUntilIdle()
        vm.selectTab(CommunitiesTab.Mine)
        vm.setQuery("sport")
        advanceUntilIdle()
        val restored = viewModel(loggedInSession(dispatcher), handle)
        assertEquals(CommunitiesTab.Mine, restored.state.value.tab)
        assertEquals("sport", restored.state.value.query)
        advanceUntilIdle()
    }

    @Test
    fun reloadAsksBothListsAgainFromPageOneAndAnEmptyListCanFillUp() = runTest(dispatcher) {
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertTrue(vm.allSlugs.isEmpty())
        assertTrue(vm.state.value.all.endReached)
        repo.answers[Triple(false, null, 1)] = repo.page(community("memy"))
        repo.asks.clear()
        vm.reload()
        advanceUntilIdle()
        assertEquals(listOf("memy"), vm.allSlugs)
        assertEquals(setOf(false, true), repo.asks.map { it.onlyJoined }.toSet())
        assertTrue(repo.asks.all { it.page == 1 })
    }

    @Test
    fun reloadSendsTheTypedTextAtOnceWithoutTheDebounce() = runTest(dispatcher) {
        val vm = viewModel(guestSession(dispatcher))
        advanceUntilIdle()
        vm.setQuery("sp")
        repo.asks.clear()
        vm.reload()
        runCurrent()
        assertTrue(repo.asks.any { it.query == "sp" }, "no waiting for the debounce")
        advanceUntilIdle()
    }

    @Test
    fun theSettingsDefaultSortIsMostPosts() {
        assertEquals(CommunitySort.MostPosts, LocalSettings().communitySort)
    }
}
