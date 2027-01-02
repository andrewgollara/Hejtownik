package pl.hejtownik.android.search

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.detail.AcceptingLogin
import pl.hejtownik.android.detail.MemorySecretStore
import pl.hejtownik.android.detail.guestSession
import pl.hejtownik.android.detail.loggedInSession
import pl.hejtownik.android.feed.ContentPreferences
import pl.hejtownik.android.feed.FakeContentPreferences
import pl.hejtownik.android.feed.FakePostRepository
import pl.hejtownik.android.feed.FakeTagRepository
import pl.hejtownik.android.feed.FeedError
import pl.hejtownik.android.feed.FeedLoadState
import pl.hejtownik.android.feed.TestFeedStrings
import pl.hejtownik.android.feed.TestNow
import pl.hejtownik.android.feed.testPost
import pl.hejtownik.android.interact.InteractionHarness
import pl.hejtownik.android.profile.FakeUserRepository
import pl.hejtownik.android.profile.testUserProfile
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.Embedded
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.auth.Credentials
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionStore
import pl.hejtownik.core.model.Community
import pl.hejtownik.core.model.CommunityCategory
import pl.hejtownik.core.model.Tag
import pl.hejtownik.core.model.UserProfile
import pl.hejtownik.core.repo.CommunityRepository
import pl.hejtownik.core.repo.CommunitySort
import pl.hejtownik.core.repo.UserRepository
import java.time.ZoneId
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModelTest {

    private class ScriptedUsers(private val rest: FakeUserRepository = FakeUserRepository()) : UserRepository by rest {
        val pages = mutableMapOf<Pair<String, Int>, List<UserProfile>>()
        val calls = mutableListOf<Triple<String, Int, Int>>()
        var failure: ApiError? = null
        var gate: CompletableDeferred<Unit>? = null

        override suspend fun search(query: String, page: Int, pageSize: Int): ApiResult<Page<UserProfile>> {
            calls += Triple(query, page, pageSize)
            val failed = failure
            val items = pages[query to page].orEmpty()
            gate?.await()
            failed?.let { return ApiResult.Err(it) }
            return ApiResult.Ok(Page(page = page, limit = pageSize, pages = 1000, total = 1000 * pageSize, embedded = Embedded(items)))
        }
    }

    private class ScriptedCommunities : CommunityRepository {
        val pages = mutableMapOf<Pair<String, Int>, List<Community>>()
        val calls = mutableListOf<Triple<String?, Int, Int>>()
        var failure: ApiError? = null

        override suspend fun communities(query: String?, category: String?, onlyJoined: Boolean, page: Int, pageSize: Int, sort: CommunitySort?): ApiResult<Page<Community>> {
            calls += Triple(query, page, pageSize)
            failure?.let { return ApiResult.Err(it) }
            val items = pages[query.orEmpty() to page].orEmpty()
            return ApiResult.Ok(Page(page = page, limit = pageSize, pages = 1000, total = 1000 * pageSize, embedded = Embedded(items)))
        }

        override suspend fun community(slug: String): ApiResult<Community> = ApiResult.Err(ApiError.NotFound)
        override suspend fun join(slug: String): ApiResult<Unit> = ApiResult.Err(ApiError.NotFound)
        override suspend fun leave(slug: String): ApiResult<Unit> = ApiResult.Err(ApiError.NotFound)
        override suspend fun members(slug: String, page: Int, pageSize: Int) = ApiResult.Err(ApiError.NotFound)
        override suspend fun categories(): ApiResult<List<CommunityCategory>> = ApiResult.Err(ApiError.NotFound)
    }

    private var dispatcher: TestDispatcher = StandardTestDispatcher()

    private fun unconfinedTest(block: suspend TestScope.() -> Unit) {
        val unconfined = UnconfinedTestDispatcher()
        dispatcher = unconfined
        Dispatchers.setMain(unconfined)
        runTest(unconfined) { block() }
    }

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val clock = object : Clock {
        override fun now(): Instant = TestNow
    }

    private class Setup(
        val viewModel: SearchViewModel,
        val posts: FakePostRepository,
        val users: ScriptedUsers,
        val history: MemorySearchHistory,
        val preferences: FakeContentPreferences,
        val communities: ScriptedCommunities,
        val tags: FakeTagRepository,
    )

    private fun TestScope.setup(
        session: SessionManager,
        posts: FakePostRepository = FakePostRepository(),
        users: ScriptedUsers = ScriptedUsers(),
        communities: ScriptedCommunities = ScriptedCommunities(),
        tags: FakeTagRepository = FakeTagRepository(),
        history: MemorySearchHistory = MemorySearchHistory(),
        preferences: FakeContentPreferences = FakeContentPreferences(ContentPreferences()),
        handle: SavedStateHandle = SavedStateHandle(),
        blocked: pl.hejtownik.android.useractions.BlockedUsersStore = pl.hejtownik.android.useractions.BlockedUsersStore(),
    ): Setup {
        val harness = InteractionHarness(dispatcher, posts, session)
        val viewModel = SearchViewModel(
            posts = posts,
            users = users,
            communities = communities,
            tags = tags,
            sessionManager = session,
            interactions = harness.interactions,
            strings = TestFeedStrings,
            history = history,
            savedState = handle,
            contentPreferences = preferences,
            clock = clock,
            zone = { ZoneId.of("Europe/Warsaw") },
            blocked = blocked,
        )
        return Setup(viewModel, posts, users, history, preferences, communities, tags)
    }

    private fun posts(vararg slugs: String) = slugs.map { testPost(slug = it) }

    private fun people(vararg names: String) = names.map { testUserProfile(username = it) }

    private val Setup.state get() = viewModel.state.value

    private val pause = SearchViewModel.DEBOUNCE_MILLIS



    @Test
    fun nothingIsRequestedUntilThereIsAQuery() = runTest(dispatcher) {
        val s = setup(guestSession(dispatcher))
        advanceUntilIdle()
        assertEquals(0, s.posts.searchQueries.size, "opening the screen asks for nothing")
        assertEquals(0, s.users.calls.size)
        assertFalse(s.state.hasQuery)
    }

    @Test
    fun aBlankOrWhitespaceQueryNeverAsksForAnythingOnEitherTab() = runTest(dispatcher) {
        val s = setup(guestSession(dispatcher))
        for (blank in listOf(" ", "   ", "\t \n")) s.viewModel.onInputChange(blank)
        s.viewModel.selectTab(SearchTab.Users)
        s.viewModel.onInputChange("  ")
        s.viewModel.submit("   ")
        s.viewModel.submit()
        advanceUntilIdle()
        assertEquals(0, s.posts.searchQueries.size)
        assertEquals(0, s.users.calls.size)
        assertEquals(emptyList(), s.history.recent.value, "a blank query is never remembered")
    }

    @Test
    fun emptyingTheBoxEmptiesTheResultsAndStopsAPendingAsk() = runTest(dispatcher) {
        val s = setup(guestSession(dispatcher))
        s.posts.searchPages[1] = posts("a", "b")
        s.viewModel.onInputChange("kot")
        advanceTimeBy(pause + 1)
        advanceUntilIdle()
        assertEquals(listOf("a", "b"), s.state.posts.items.map { it.slug })

        s.viewModel.onInputChange("")
        advanceUntilIdle()
        assertFalse(s.state.hasQuery)
        assertEquals(emptyList(), s.state.posts.items)


        s.viewModel.onInputChange("pies")
        s.viewModel.onInputChange("  ")
        advanceTimeBy(pause * 3)
        assertEquals(1, s.posts.searchQueries.size, "only the first query was ever asked")
    }



    @Test
    fun theQueryIsAskedForOnlyAfterAPauseInTyping() = runTest(dispatcher) {
        val s = setup(guestSession(dispatcher))
        s.viewModel.onInputChange("k")
        advanceTimeBy(pause / 2)
        s.viewModel.onInputChange("ko")
        advanceTimeBy(pause - 1)
        assertEquals(0, s.posts.searchQueries.size, "the pause starts again with each keystroke")
        advanceTimeBy(2)
        advanceUntilIdle()
        assertEquals(listOf("ko"), s.posts.searchQueries.map { it.text }, "one request, for what was typed last")
    }

    @Test
    fun typingBackToTheQueryInForceAsksForNothingNew() = runTest(dispatcher) {
        val s = setup(guestSession(dispatcher))
        s.viewModel.onInputChange("kot")
        advanceTimeBy(pause + 1)
        advanceUntilIdle()
        s.viewModel.onInputChange("kot ")
        s.viewModel.onInputChange("kot")
        advanceTimeBy(pause * 2)
        advanceUntilIdle()
        assertEquals(1, s.posts.searchQueries.size)
    }

    @Test
    fun theKeyboardsSearchKeyAsksAtOnceAndRemembersTheQuery() = runTest(dispatcher) {
        val s = setup(guestSession(dispatcher))
        s.viewModel.onInputChange("  kot  ")
        s.viewModel.submit()
        advanceUntilIdle()
        assertEquals(listOf("kot"), s.posts.searchQueries.map { it.text }, "trimmed, and asked once: the pending ask was replaced")
        assertEquals(listOf("kot"), s.history.recent.value)
        advanceTimeBy(pause * 2)
        assertEquals(1, s.posts.searchQueries.size)
    }

    @Test
    fun aTypedQueryIsNotRememberedUntilItIsSubmittedOrALeadsToAResult() = runTest(dispatcher) {
        val s = setup(guestSession(dispatcher))
        s.posts.searchPages[1] = posts("a")
        s.viewModel.onInputChange("kot")
        advanceTimeBy(pause + 1)
        advanceUntilIdle()
        assertEquals(emptyList(), s.history.recent.value, "keystrokes are not history")
        s.viewModel.onResultOpened()
        assertEquals(listOf("kot"), s.history.recent.value)
    }

    @Test
    fun aRecentSearchFillsTheBoxAndSearchesAtOnce() = runTest(dispatcher) {
        val s = setup(guestSession(dispatcher), history = MemorySearchHistory(listOf("pies", "kot")))
        assertEquals(listOf("pies", "kot"), s.state.recent)
        s.viewModel.submit("pies")
        advanceUntilIdle()
        assertEquals("pies", s.state.input)
        assertEquals("pies", s.state.query)
        assertEquals(listOf("pies"), s.posts.searchQueries.map { it.text })
        assertEquals(listOf("pies", "kot"), s.history.recent.value)
    }

    @Test
    fun recentSearchesCanBeForgottenOneByOneOrAllAtOnce() = runTest(dispatcher) {
        val s = setup(guestSession(dispatcher), history = MemorySearchHistory(listOf("pies", "kot")))
        s.viewModel.forgetRecent("pies")
        advanceUntilIdle()
        assertEquals(listOf("kot"), s.state.recent)
        s.viewModel.clearRecent()
        advanceUntilIdle()
        assertEquals(emptyList(), s.state.recent)
    }



    @Test
    fun thePostsAreAskedOfTheSearchEndpointNotTheFeedWithOnlyThePhraseAndThePageForAGuest() = runTest(dispatcher) {
        val s = setup(guestSession(dispatcher))
        s.viewModel.submit("Żółw")
        advanceUntilIdle()
        val query = s.posts.searchQueries.single()
        assertEquals("Żółw", query.text)
        assertEquals(1, query.page)
        assertEquals(0, s.posts.feedQueries.size, "GET /posts ignores the query: it is never used for a search")
        assertNull(query.showNsfw)
        assertNull(query.showControversial)
        assertNull(query.showWarContent)
    }

    @Test
    fun aMembersAccountSettingsAreSentWithTheSearchAndTheSearchWaitsForThem() = runTest(dispatcher) {
        val preferences = FakeContentPreferences(ContentPreferences.Loading)
        val s = setup(loggedInSession(dispatcher), preferences = preferences)
        s.viewModel.submit("kot")
        advanceUntilIdle()
        assertEquals(0, s.posts.searchQueries.size, "the account's settings are being read: nothing is asked yet")

        preferences.flow.value = ContentPreferences(showNsfw = false, showControversial = true, showWarContent = false)
        advanceUntilIdle()
        val query = s.posts.searchQueries.single()
        assertEquals("kot", query.text)
        assertEquals(false, query.showNsfw)
        assertEquals(true, query.showControversial)
        assertEquals(false, query.showWarContent)
    }

    @Test
    fun aChangeOfTheContentSettingsStartsTheSearchOver() = runTest(dispatcher) {
        val preferences = FakeContentPreferences(ContentPreferences(showNsfw = false))
        val s = setup(loggedInSession(dispatcher), preferences = preferences)
        s.posts.searchPages[1] = posts("a")
        s.viewModel.submit("kot")
        advanceUntilIdle()
        assertEquals(1, s.posts.searchQueries.size)

        preferences.flow.value = ContentPreferences(showNsfw = true)
        advanceUntilIdle()
        assertEquals(2, s.posts.searchQueries.size)
        assertEquals(true, s.posts.searchQueries.last().showNsfw)
    }

    @Test
    fun aQueryOfOneCharacterAsksForNoPostsAndSaysSoWhileThePeopleAreStillSearched() = runTest(dispatcher) {
        val users = ScriptedUsers().apply { pages["k" to 1] = people("kasia") }
        val s = setup(guestSession(dispatcher), users = users)
        s.viewModel.submit("k")
        advanceUntilIdle()
        assertTrue(s.state.postsQueryTooShort)
        assertFalse(s.state.postsQueryLongEnough)
        assertEquals(0, s.posts.searchQueries.size, "the server would answer 400 'Wpisz co najmniej 2 znaki'")
        assertEquals(0, s.posts.feedQueries.size)
        assertEquals(emptyList(), s.state.posts.items)

        s.viewModel.selectTab(SearchTab.Users)
        advanceUntilIdle()
        assertEquals(listOf("kasia"), s.state.users.items.map { it.username }, "names are searched from one character")
        s.viewModel.selectTab(SearchTab.Posts)
        advanceUntilIdle()
        assertEquals(0, s.posts.searchQueries.size, "back on Wpisy: still too short")
    }

    @Test
    fun growingTheQueryToTwoCharactersAsksForThePostsAndShrinkingItEmptiesThem() = runTest(dispatcher) {
        val s = setup(guestSession(dispatcher))
        s.posts.searchPages[1] = posts("a")
        s.viewModel.submit("ko")
        advanceUntilIdle()
        assertEquals(listOf("ko"), s.posts.searchQueries.map { it.text })
        assertFalse(s.state.postsQueryTooShort)
        assertEquals(listOf("a"), s.state.posts.items.map { it.slug })

        s.viewModel.submit("k")
        advanceUntilIdle()
        assertTrue(s.state.postsQueryTooShort)
        assertEquals(emptyList(), s.state.posts.items, "the results of the old query are gone")
        assertEquals(1, s.posts.searchQueries.size)

        s.viewModel.submit("kot")
        advanceUntilIdle()
        assertEquals(listOf("ko", "kot"), s.posts.searchQueries.map { it.text })
    }

    @Test
    fun noQueryIsNeitherTooShortNorLongEnough() {
        val state = SearchUiState()
        assertFalse(state.postsQueryTooShort)
        assertFalse(state.postsQueryLongEnough)
        assertTrue(SearchUiState(query = "ab").postsQueryLongEnough)
        assertTrue(SearchUiState(query = "a").postsQueryTooShort)
    }

    @Test
    fun pagesFollowAndAnEmptyPageEndsTheList() = runTest(dispatcher) {
        val s = setup(guestSession(dispatcher))
        s.posts.searchPages[1] = posts("a", "b")
        s.posts.searchPages[2] = posts("c")
        s.viewModel.submit("kot")
        advanceUntilIdle()
        s.viewModel.loadNext()
        advanceUntilIdle()
        assertEquals(listOf("a", "b", "c"), s.state.posts.items.map { it.slug })
        assertEquals(listOf(1, 2), s.posts.searchQueries.map { it.page })
        s.viewModel.loadNext()
        advanceUntilIdle()
        assertTrue(s.state.posts.endReached, "an empty page is the end, whatever the capped page count says")
        s.viewModel.loadNext()
        advanceUntilIdle()
        assertEquals(3, s.posts.searchQueries.size)
    }

    @Test
    fun theSearchesRealPageCountEndsTheListWithoutAnExtraRequest() = runTest(dispatcher) {

        val s = setup(guestSession(dispatcher))
        s.posts.lastPage = 2
        s.posts.searchPages[1] = posts("a")
        s.posts.searchPages[2] = posts("b")
        s.viewModel.submit("kot")
        advanceUntilIdle()
        s.viewModel.loadNext()
        advanceUntilIdle()
        assertEquals(listOf("a", "b"), s.state.posts.items.map { it.slug })
        assertTrue(s.state.posts.endReached)
        s.viewModel.loadNext()
        advanceUntilIdle()
        assertEquals(2, s.posts.searchQueries.size, "no third page is asked for")
    }

    @Test
    fun noResultsIsTheEmptyStateNotAnError() = runTest(dispatcher) {
        val s = setup(guestSession(dispatcher))
        s.viewModel.submit("zzzqqq")
        advanceUntilIdle()
        assertEquals(FeedLoadState.Empty, s.state.posts.loadState)
    }

    @Test
    fun theFirstPageIsLoadingUntilItArrivesAndAFailureCanBeRetried() = runTest(dispatcher) {
        val s = setup(guestSession(dispatcher))
        s.posts.feedFailure = ApiError.Network(RuntimeException("offline"))
        s.viewModel.submit("kot")
        assertEquals(FeedLoadState.Initial, s.state.posts.loadState)
        advanceUntilIdle()
        assertEquals(FeedLoadState.Error(FeedError.Network), s.state.posts.loadState)

        s.posts.feedFailure = null
        s.posts.searchPages[1] = posts("a")
        s.viewModel.retry()
        advanceUntilIdle()
        assertEquals(FeedLoadState.Content, s.state.posts.loadState)
    }

    @Test
    fun submittingTheQueryAlreadyInForceAfterAFailureTriesAgain() = runTest(dispatcher) {
        val s = setup(guestSession(dispatcher))
        s.posts.feedFailure = ApiError.Server(500)
        s.viewModel.submit("kot")
        advanceUntilIdle()
        s.posts.feedFailure = null
        s.posts.searchPages[1] = posts("a")
        s.viewModel.submit("kot")
        advanceUntilIdle()
        assertEquals(listOf("a"), s.state.posts.items.map { it.slug })
    }

    @Test
    fun theAnswerToAnOlderQueryNeverLandsInTheNewOne() = runTest(dispatcher) {
        val s = setup(guestSession(dispatcher))
        val gate = CompletableDeferred<Unit>()
        s.posts.gate = gate
        s.posts.ignoreCancellation = true
        s.posts.searchPages[1] = posts("old")
        s.viewModel.submit("stare")
        advanceUntilIdle()
        s.posts.searchPages[1] = posts("new")
        s.viewModel.submit("nowe")
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("new"), s.state.posts.items.map { it.slug })
    }

    @Test
    fun aGuestsHeartGoesToTheLoginAndAMembersIsSent() = runTest(dispatcher) {
        val guest = setup(guestSession(dispatcher))
        guest.posts.searchPages[1] = posts("a")
        guest.viewModel.submit("kot")
        advanceUntilIdle()
        var asked = 0
        guest.viewModel.toggleLike("a", true) { asked++ }
        advanceUntilIdle()
        assertEquals(1, asked)
        assertEquals(emptyList(), guest.posts.likeCalls, "a guest sends nothing")

        val member = setup(loggedInSession(dispatcher))
        member.posts.searchPages[1] = posts("a")
        member.viewModel.submit("kot")
        advanceUntilIdle()
        member.viewModel.toggleLike("a", true) { error("a member is not sent to the login") }
        advanceUntilIdle()
        assertEquals(listOf("like:a"), member.posts.likeCalls)
    }



    @Test
    fun theUsersAreAskedForOnlyWhenTheirTabIsOpenedAndForTheQueryInForceThen() = runTest(dispatcher) {
        val s = setup(guestSession(dispatcher))
        s.users.pages["kas" to 1] = people("kasia", "kastor")
        s.viewModel.submit("kas")
        advanceUntilIdle()
        assertEquals(0, s.users.calls.size, "the open tab is Wpisy")

        s.viewModel.selectTab(SearchTab.Users)
        advanceUntilIdle()
        assertEquals(listOf(Triple("kas", 1, 20)), s.users.calls)
        assertEquals(listOf("kasia", "kastor"), s.state.users.items.map { it.username })

        s.viewModel.selectTab(SearchTab.Posts)
        s.viewModel.selectTab(SearchTab.Users)
        advanceUntilIdle()
        assertEquals(1, s.users.calls.size, "a tab already loaded for this query is not asked again")
    }

    @Test
    fun aUserTheViewerBlockedIsNotListedInTheUserSearch() = runTest(dispatcher) {
        val blocked = pl.hejtownik.android.useractions.BlockedUsersStore().also { it.set("KASTOR", true) }
        val s = setup(guestSession(dispatcher), blocked = blocked)
        s.users.pages["kas" to 1] = people("kasia", "kastor", "kasper")
        s.viewModel.submit("kas")
        s.viewModel.selectTab(SearchTab.Users)
        advanceUntilIdle()
        assertEquals(listOf("kasia", "kasper"), s.state.users.items.map { it.username })
    }

    @Test
    fun aNewQueryOnTheUsersTabAsksForUsersAndLeavesThePostsForWhenTheirTabIsOpened() = runTest(dispatcher) {
        val s = setup(guestSession(dispatcher))
        s.viewModel.selectTab(SearchTab.Users)
        s.users.pages["kas" to 1] = people("kasia")
        s.users.pages["jan" to 1] = people("janek")
        s.viewModel.submit("kas")
        advanceUntilIdle()
        s.viewModel.submit("jan")
        advanceUntilIdle()
        assertEquals(listOf("janek"), s.state.users.items.map { it.username })
        assertEquals(0, s.posts.searchQueries.size, "the posts tab was never opened")

        s.posts.searchPages[1] = posts("p")
        s.viewModel.selectTab(SearchTab.Posts)
        advanceUntilIdle()
        assertEquals(listOf("jan"), s.posts.searchQueries.map { it.text })
    }

    @Test
    fun theUsersPageAndAnEmptyPageEndsThem() = runTest(dispatcher) {
        val s = setup(guestSession(dispatcher))
        s.users.pages["kas" to 1] = people("a", "b")
        s.users.pages["kas" to 2] = people("B", "c")
        s.viewModel.selectTab(SearchTab.Users)
        s.viewModel.submit("kas")
        advanceUntilIdle()
        s.viewModel.loadNext()
        advanceUntilIdle()
        assertEquals(listOf("a", "b", "c"), s.state.users.items.map { it.username }, "somebody shown already is not listed twice")
        s.viewModel.loadNext()
        advanceUntilIdle()
        assertTrue(s.state.users.endReached)
        s.viewModel.loadNext()
        advanceUntilIdle()
        assertEquals(listOf(1, 2, 3), s.users.calls.map { it.second })
    }

    @Test
    fun noUsersIsTheEmptyStateAndAFailureCanBeRetriedAndAPageFailureKeepsTheList() = runTest(dispatcher) {
        val s = setup(guestSession(dispatcher))
        s.viewModel.selectTab(SearchTab.Users)
        s.viewModel.submit("zzz")
        advanceUntilIdle()
        assertEquals(FeedLoadState.Empty, s.state.users.loadState)

        s.users.failure = ApiError.RateLimited(null)
        s.viewModel.submit("kas")
        advanceUntilIdle()
        assertEquals(FeedLoadState.Error(FeedError.RateLimited), s.state.users.loadState)

        s.users.failure = null
        s.users.pages["kas" to 1] = people("a")
        s.viewModel.retry()
        advanceUntilIdle()
        assertEquals(FeedLoadState.Content, s.state.users.loadState)

        s.users.failure = ApiError.Server(503)
        s.viewModel.loadNext()
        advanceUntilIdle()
        assertEquals(FeedError.Server, s.state.users.appendError)
        assertEquals(listOf("a"), s.state.users.items.map { it.username }, "a failed page keeps what was shown")
        s.users.failure = null
        s.viewModel.retry()
        advanceUntilIdle()
        assertNull(s.state.users.appendError)
    }

    @Test
    fun aRefreshKeepsTheUsersUnderTheIndicatorAndAFailedOneIsABar() = runTest(dispatcher) {
        val s = setup(guestSession(dispatcher))
        s.users.pages["kas" to 1] = people("a")
        s.viewModel.selectTab(SearchTab.Users)
        s.viewModel.submit("kas")
        advanceUntilIdle()
        s.users.failure = ApiError.Network(RuntimeException("x"))
        s.viewModel.refresh()
        advanceUntilIdle()
        assertEquals(FeedError.Network, s.state.users.refreshError)
        assertEquals(listOf("a"), s.state.users.items.map { it.username })
        assertFalse(s.state.users.refreshing)
    }

    @Test
    fun theUsersWorkForAMemberAsForAGuest() = runTest(dispatcher) {
        val s = setup(loggedInSession(dispatcher))
        s.users.pages["kas" to 1] = people("kasia")
        s.viewModel.selectTab(SearchTab.Users)
        s.viewModel.submit("kas")
        advanceUntilIdle()
        assertEquals(listOf("kasia"), s.state.users.items.map { it.username })
    }

    @Test
    fun aUsersAnswerToAnOlderQueryIsDropped() = runTest(dispatcher) {
        val s = setup(guestSession(dispatcher))
        val gate = CompletableDeferred<Unit>()
        s.users.gate = gate
        s.users.pages["a" to 1] = people("old")
        s.users.pages["b" to 1] = people("new")
        s.viewModel.selectTab(SearchTab.Users)
        s.viewModel.submit("a")
        advanceUntilIdle()
        s.viewModel.submit("b")
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("new"), s.state.users.items.map { it.username })
    }



    @Test
    fun theBoxAndTheTabSurviveProcessDeathAndTheResultsAreAskedForAgain() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val first = setup(guestSession(dispatcher), handle = handle)
        first.viewModel.selectTab(SearchTab.Users)
        first.viewModel.onInputChange("kas")
        advanceUntilIdle()

        val users = ScriptedUsers().apply { pages["kas" to 1] = people("kasia") }
        val second = setup(guestSession(dispatcher), users = users, handle = handle)
        advanceUntilIdle()
        assertEquals("kas", second.state.input)
        assertEquals("kas", second.state.query)
        assertEquals(SearchTab.Users, second.state.tab)
        assertEquals(listOf("kasia"), second.state.users.items.map { it.username })
        assertEquals(0, second.posts.searchQueries.size, "the posts tab is not open: only the users are asked for")
    }

    @Test
    fun aSavedStateThatStillHoldsTheRemovedTypeFilterKeyIsReadWithoutTrouble() = runTest(dispatcher) {

        val handle = SavedStateHandle(mapOf(SearchViewModel.KEY_INPUT to "kot", "search_type" to "Article"))
        val s = setup(guestSession(dispatcher), handle = handle)
        s.posts.searchPages[1] = posts("a")
        advanceUntilIdle()
        assertEquals("kot", s.state.query)
        assertEquals(SearchTab.Posts, s.state.tab)
        assertEquals(listOf("kot"), s.posts.searchQueries.map { it.text }, "the stale key narrows nothing")
        assertEquals(listOf("a"), s.state.posts.items.map { it.slug })
    }

    @Test
    fun aRestoredQueryOnThePostsTabAsksForThePostsOnce() = runTest(dispatcher) {
        val handle = SavedStateHandle(mapOf(SearchViewModel.KEY_INPUT to "kot"))
        val s = setup(guestSession(dispatcher), handle = handle)
        advanceUntilIdle()
        assertEquals(listOf("kot"), s.posts.searchQueries.map { it.text })
    }

    @Test
    fun theRecentSearchesFollowTheStore() = runTest(dispatcher) {
        val s = setup(guestSession(dispatcher))
        advanceUntilIdle()
        s.history.remember("kot")
        advanceUntilIdle()
        assertIs<List<String>>(s.state.recent)
        assertEquals(listOf("kot"), s.state.recent)
    }



    @Test
    fun aRestoredQueryOnTheUsersTabNeverAsksForThePostsUntilTheirTabIsOpened() = unconfinedTest {
        val handle = SavedStateHandle(mapOf(SearchViewModel.KEY_INPUT to "kas", SearchViewModel.KEY_TAB to SearchTab.Users.name))
        val users = ScriptedUsers().apply { pages["kas" to 1] = people("kasia") }
        val s = setup(guestSession(dispatcher), users = users, handle = handle)
        s.posts.searchPages[1] = posts("p")
        assertEquals(0, s.posts.searchQueries.size, "not even a request that was cancelled at once")
        assertEquals(listOf("kasia"), s.state.users.items.map { it.username })

        s.viewModel.selectTab(SearchTab.Posts)
        assertEquals(listOf("kas"), s.posts.searchQueries.map { it.text })
        assertEquals(listOf("p"), s.state.posts.items.map { it.slug }, "opening Wpisy later loads them, no spinner for ever")
    }

    @Test
    fun aLoginOrAChangeOfSettingsWhileTheUsersAreOpenAsksForNoPostsAndTheyLoadWhenTheirTabIsOpened() = unconfinedTest {
        val manager = SessionManager(AcceptingLogin, SessionStore(MemorySecretStore()), workContext = dispatcher).also { it.restore() }
        val preferences = FakeContentPreferences(ContentPreferences(showNsfw = false))
        val s = setup(manager, preferences = preferences)
        s.posts.searchPages[1] = posts("p")
        s.users.pages["kas" to 1] = people("kasia")
        s.viewModel.submit("kas")
        assertEquals(1, s.posts.searchQueries.size, "the posts tab is open first")
        s.viewModel.selectTab(SearchTab.Users)
        assertEquals(1, s.users.calls.size)

        manager.login(Credentials(username = "kasia", password = "not-a-real-password"))
        preferences.flow.value = ContentPreferences(showNsfw = true)
        assertEquals(1, s.posts.searchQueries.size, "a new session and new settings ask for no posts while Użytkownicy is open")

        s.viewModel.selectTab(SearchTab.Posts)
        assertEquals(2, s.posts.searchQueries.size)
        assertEquals(true, s.posts.searchQueries.last().showNsfw, "the posts are asked for with the settings in force now")
        assertEquals(listOf("p"), s.state.posts.items.map { it.slug })
    }

    @Test
    fun theBoxAndTheSavedQueryAreCapped() = unconfinedTest {
        val long = "a".repeat(RecentSearches.MAX_LENGTH + 50)
        val restored = setup(guestSession(dispatcher), handle = SavedStateHandle(mapOf(SearchViewModel.KEY_INPUT to long)))
        assertEquals(RecentSearches.MAX_LENGTH, restored.state.input.length)
        val s = setup(guestSession(dispatcher))
        s.viewModel.onInputChange(long)
        assertEquals(RecentSearches.MAX_LENGTH, s.state.input.length)
        s.viewModel.submit(long)
        assertEquals(RecentSearches.MAX_LENGTH, s.state.query.length)
    }



    private fun communityOf(slug: String, members: Int = 10, category: String? = null) =
        Community(name = slug.replaceFirstChar { it.uppercase() }, slug = slug, numMembers = members, category = category?.let { CommunityCategory(name = it, slug = it) })

    private fun tagsOf(vararg names: String) = names.map { Tag(name = it, numPosts = 7) }

    @Test
    fun theTabsAreFourAndTheSavedNameOfAnyOfThemIsReadBack() {
        assertEquals(listOf("Posts", "Users", "Communities", "Tags"), SearchTab.entries.map { it.name })
        for (tab in SearchTab.entries) assertEquals(tab, SearchTab.fromSavedName(tab.name))
        assertEquals(SearchTab.Posts, SearchTab.fromSavedName("Gone"))
    }

    @Test
    fun theCommunitiesAreAskedForOnlyWhenTheirTabIsOpenedFromTwoCharactersWithOnlyTheQuery() = runTest(dispatcher) {
        val s = setup(guestSession(dispatcher))
        s.communities.pages["ko" to 1] = listOf(communityOf("koty", members = 1500, category = "Zwierzęta"), communityOf("koty"))
        s.viewModel.submit("ko")
        advanceUntilIdle()
        assertEquals(0, s.communities.calls.size, "the open tab is Wpisy")
        assertEquals(0, s.tags.calls.size)

        s.viewModel.selectTab(SearchTab.Communities)
        advanceUntilIdle()
        assertEquals(listOf(Triple<String?, Int, Int>("ko", 1, 20)), s.communities.calls)
        assertEquals(0, s.tags.calls.size, "only the open tab is asked for")
        assertEquals(listOf("koty"), s.state.communities.items.map { it.slug }, "a community already shown is not listed twice")
        val row = s.state.communities.items.single()
        assertEquals("Koty", row.name)
        assertEquals(1500, row.members)
        assertEquals("Zwierzęta", row.category)

        s.viewModel.selectTab(SearchTab.Posts)
        s.viewModel.selectTab(SearchTab.Communities)
        advanceUntilIdle()
        assertEquals(1, s.communities.calls.size, "a tab already loaded for this query is not asked again")
    }

    @Test
    fun theTagsAreAskedForOnlyWhenTheirTabIsOpenedAndKeepTheirNameWithoutTheHash() = runTest(dispatcher) {
        val s = setup(guestSession(dispatcher))
        s.tags.answers["ko" to 1] = tagsOf("koty", "Koty", "kojot")
        s.viewModel.selectTab(SearchTab.Tags)
        s.viewModel.submit("ko")
        advanceUntilIdle()
        assertEquals(listOf<Pair<String?, Int>>("ko" to 1), s.tags.calls)
        assertEquals(0, s.communities.calls.size)
        assertEquals(listOf("koty", "kojot"), s.state.tags.items.map { it.name })
        assertEquals(7, s.state.tags.items.first().posts)
    }

    @Test
    fun aQueryOfOneCharacterAsksForNeitherCommunitiesNorTagsAndSaysSo() = runTest(dispatcher) {
        val s = setup(guestSession(dispatcher))
        s.viewModel.submit("k")
        for (tab in listOf(SearchTab.Communities, SearchTab.Tags)) {
            s.viewModel.selectTab(tab)
            advanceUntilIdle()
            assertTrue(s.state.queryTooShort, "$tab")
        }
        s.viewModel.selectTab(SearchTab.Users)
        advanceUntilIdle()
        assertFalse(s.state.queryTooShort, "names are searched from one character")
        assertEquals(0, s.communities.calls.size)
        assertEquals(0, s.tags.calls.size)

        s.viewModel.selectTab(SearchTab.Tags)
        s.viewModel.submit("ko")
        advanceUntilIdle()
        assertFalse(s.state.queryTooShort)
        assertEquals(listOf<Pair<String?, Int>>("ko" to 1), s.tags.calls)
    }

    @Test
    fun theCommunitiesAndTagsPageAndAnEmptyPageEndsThem() = runTest(dispatcher) {
        val s = setup(guestSession(dispatcher))
        s.communities.pages["ko" to 1] = listOf(communityOf("a"))
        s.communities.pages["ko" to 2] = listOf(communityOf("b"))
        s.tags.answers["ko" to 1] = tagsOf("a")
        s.tags.answers["ko" to 2] = tagsOf("b")
        s.viewModel.selectTab(SearchTab.Communities)
        s.viewModel.submit("ko")
        advanceUntilIdle()
        s.viewModel.loadNext()
        advanceUntilIdle()
        s.viewModel.loadNext()
        advanceUntilIdle()
        assertEquals(listOf("a", "b"), s.state.communities.items.map { it.slug })
        assertTrue(s.state.communities.endReached)
        assertEquals(listOf(1, 2, 3), s.communities.calls.map { it.second })

        s.viewModel.selectTab(SearchTab.Tags)
        advanceUntilIdle()
        s.viewModel.loadNext()
        advanceUntilIdle()
        s.viewModel.loadNext()
        advanceUntilIdle()
        assertEquals(listOf("a", "b"), s.state.tags.items.map { it.name })
        assertTrue(s.state.tags.endReached)
        assertEquals(listOf(1, 2, 3), s.tags.calls.map { it.second })
    }

    @Test
    fun noCommunitiesOrTagsIsTheEmptyStateAndAFailureCanBeRetried() = runTest(dispatcher) {
        val s = setup(guestSession(dispatcher))
        s.viewModel.selectTab(SearchTab.Communities)
        s.viewModel.submit("zz")
        advanceUntilIdle()
        assertEquals(FeedLoadState.Empty, s.state.communities.loadState)

        s.communities.failure = ApiError.RateLimited(null)
        s.viewModel.submit("ko")
        advanceUntilIdle()
        assertEquals(FeedLoadState.Error(FeedError.RateLimited), s.state.communities.loadState)
        s.communities.failure = null
        s.communities.pages["ko" to 1] = listOf(communityOf("koty"))
        s.viewModel.retry()
        advanceUntilIdle()
        assertEquals(FeedLoadState.Content, s.state.communities.loadState)

        s.viewModel.selectTab(SearchTab.Tags)
        advanceUntilIdle()
        assertEquals(FeedLoadState.Empty, s.state.tags.loadState)
        s.tags.failure = ApiError.Server(503)
        s.viewModel.submit("ko")
        s.viewModel.submit("kot")
        advanceUntilIdle()
        assertEquals(FeedLoadState.Error(FeedError.Server), s.state.tags.loadState)
        s.tags.failure = null
        s.tags.answers["kot" to 1] = tagsOf("koty")
        s.viewModel.retry()
        advanceUntilIdle()
        assertEquals(listOf("koty"), s.state.tags.items.map { it.name })
        assertEquals(0, s.tags.calls.count { it.first == "ko" && it.second == 2 })
    }

    @Test
    fun aNewQueryEmptiesTheOtherTabsAndTheyAskAgainWhenOpened() = runTest(dispatcher) {
        val s = setup(guestSession(dispatcher))
        s.communities.pages["ko" to 1] = listOf(communityOf("koty"))
        s.communities.pages["ps" to 1] = listOf(communityOf("psy"))
        s.viewModel.selectTab(SearchTab.Communities)
        s.viewModel.submit("ko")
        advanceUntilIdle()
        s.viewModel.selectTab(SearchTab.Tags)
        s.viewModel.submit("ps")
        advanceUntilIdle()
        assertEquals(emptyList(), s.state.communities.items)
        s.viewModel.selectTab(SearchTab.Communities)
        advanceUntilIdle()
        assertEquals(listOf("psy"), s.state.communities.items.map { it.slug })
    }

    @Test
    fun theCommunitiesAndTagsTabSurvivesProcessDeathAndOnlyThatTabIsAskedFor() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val first = setup(guestSession(dispatcher), handle = handle)
        first.viewModel.selectTab(SearchTab.Communities)
        first.viewModel.onInputChange("kot")
        advanceUntilIdle()

        val communities = ScriptedCommunities().apply { pages["kot" to 1] = listOf(communityOf("koty")) }
        val tags = FakeTagRepository()
        val second = setup(guestSession(dispatcher), communities = communities, tags = tags, handle = handle)
        advanceUntilIdle()
        assertEquals(SearchTab.Communities, second.state.tab)
        assertEquals(listOf("koty"), second.state.communities.items.map { it.slug })
        assertEquals(0, second.posts.searchQueries.size)
        assertEquals(0, second.users.calls.size)
        assertEquals(0, tags.calls.size)

        val third = setup(guestSession(dispatcher), handle = SavedStateHandle().also { it[SearchViewModel.KEY_TAB] = "Tags"; it[SearchViewModel.KEY_INPUT] = "kot" })
        advanceUntilIdle()
        assertEquals(SearchTab.Tags, third.state.tab)
        assertEquals(listOf<Pair<String?, Int>>("kot" to 1), third.tags.calls)
        assertEquals(0, third.communities.calls.size)
    }
}
