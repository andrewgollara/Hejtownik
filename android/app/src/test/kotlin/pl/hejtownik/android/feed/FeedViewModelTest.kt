package pl.hejtownik.android.feed

import pl.hejtownik.android.community.CommunityPick
import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.interact.InteractionHarness
import pl.hejtownik.android.interact.SnackbarActionLabel
import pl.hejtownik.android.interact.SnackbarText
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.Credentials
import pl.hejtownik.core.auth.LoginError
import pl.hejtownik.core.auth.LoginResult
import pl.hejtownik.core.auth.LoginStrategy
import pl.hejtownik.core.auth.SecretStore
import pl.hejtownik.core.auth.Session
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.auth.SessionStore
import pl.hejtownik.core.model.AccountSettings
import pl.hejtownik.core.model.DefaultPostType
import pl.hejtownik.core.model.PostType
import pl.hejtownik.core.repo.FeedSort
import pl.hejtownik.core.repo.Period
import java.io.IOException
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
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class FeedViewModelTest {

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

    private object NeverLogin : LoginStrategy {
        override suspend fun login(credentials: Credentials): LoginResult = LoginResult.Err(LoginError.FlowChanged("unused"))
    }

    private object AcceptingLogin : LoginStrategy {
        override suspend fun login(credentials: Credentials): LoginResult =
            LoginResult.Ok(Session(accessToken = "fake-token", expiresAtEpochMillis = 4_102_444_800_000L, username = credentials.username))
    }

    private fun sessionManager() = SessionManager(NeverLogin, SessionStore(MemorySecretStore()), workContext = dispatcher)

    private suspend fun loggedIn(): SessionManager {
        val store = SessionStore(MemorySecretStore())
        store.saveSession(Session(accessToken = "fake-token", expiresAtEpochMillis = 4_102_444_800_000L, username = "kasia"))
        return SessionManager(NeverLogin, store, workContext = dispatcher).also { it.restore() }
    }

    private suspend fun guest(): SessionManager = sessionManager().also { it.restore() }

    private suspend fun guestWhoCanLogIn(): SessionManager =
        SessionManager(AcceptingLogin, SessionStore(MemorySecretStore()), workContext = dispatcher).also { it.restore() }

    private val fakeCredentials = Credentials(username = "kasia", password = "not-a-real-password")

    private fun guestBlocking(): SessionManager = sessionManager()

    private var now: Instant = TestNow

    private val clock = object : Clock {
        override fun now(): Instant = now
    }

    private fun viewModel(
        posts: FakePostRepository,
        session: SessionManager,
        handle: SavedStateHandle = SavedStateHandle(),
        harness: InteractionHarness = InteractionHarness(dispatcher, posts, session),
        contentPreferences: ContentPreferencesSource = ContentPreferencesSource.None,
    ) = FeedViewModel(
        posts = posts,
        sessionManager = session,
        interactions = harness.interactions,
        strings = TestFeedStrings,
        savedState = handle,
        clock = clock,
        zone = { ZoneId.of("Europe/Warsaw") },
        contentPreferences = contentPreferences,
    )

    private fun posts(vararg slugs: String) = slugs.map { testPost(slug = it) }

    private val FeedViewModel.current get() = state.value

    private fun FeedViewModel.slugs() = current.items.map { it.slug }

    @Test
    fun startsInitialThenShowsTheFirstPage() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = posts("a", "b", "c") }
        val viewModel = viewModel(repo, guest())
        viewModel.state.test {
            val initial = awaitItem()
            assertEquals(FeedLoadState.Initial, initial.loadState)
            assertTrue(initial.items.isEmpty())
            val loaded = awaitItem()
            assertEquals(FeedLoadState.Content, loaded.loadState)
            assertEquals(listOf("a", "b", "c"), loaded.items.map { it.slug })
            assertFalse(loaded.refreshing)
            assertFalse(loaded.appending)
            assertFalse(loaded.endReached)
        }
    }

    @Test
    fun theFirstRequestIsTheHomePageNewestFirstPageOfTwentyWithNoPeriodWindow() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = posts("a") }
        val viewModel = viewModel(repo, guest())
        advanceUntilIdle()
        val query = repo.feedQueries.single()
        assertEquals(FeedView.Homepage, viewModel.current.view)
        assertTrue(query.homepage, "the home page is the default view and works for a guest")
        assertEquals(FeedSort.Newest, query.sort)
        assertEquals(Period.All, query.period)
        assertEquals(1, query.page)
        assertEquals(20, query.pageSize)
        assertEquals(emptyList(), query.tags)
        assertEquals(emptyList(), query.types)
        assertFalse(query.followed || query.favorited || query.video)
        assertNull(query.community)
    }

    @Test
    fun theCardsAreMappedWithTheInjectedClockAndStrings() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = posts("a") }
        val viewModel = viewModel(repo, guest())
        advanceUntilIdle()
        assertEquals("2 godz. temu", viewModel.current.items.single().card.timeLabel)
    }

    @Test
    fun anEmptyFirstPageIsTheEmptyState() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = emptyList() }
        val viewModel = viewModel(repo, guest())
        advanceUntilIdle()
        assertEquals(FeedLoadState.Empty, viewModel.current.loadState)
        assertTrue(viewModel.current.endReached)
    }

    @Test
    fun loadNextAppendsThePageAfter() = runTest(dispatcher) {
        val repo = FakePostRepository().apply {
            feedPages[1] = posts("a", "b")
            feedPages[2] = posts("c", "d")
        }
        val viewModel = viewModel(repo, guest())
        advanceUntilIdle()
        repo.gate = CompletableDeferred()
        viewModel.loadNext()
        runCurrent()
        assertTrue(viewModel.current.appending)
        assertEquals(listOf("a", "b"), viewModel.slugs(), "the list is untouched until the page arrives")
        repo.gate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("a", "b", "c", "d"), viewModel.slugs())
        assertFalse(viewModel.current.appending)
        assertEquals(listOf(1, 2), repo.feedQueries.map { it.page })
    }

    @Test
    fun aPostThatShiftedOntoTheNextPageIsNotShownTwice() = runTest(dispatcher) {

        val repo = FakePostRepository().apply {
            feedPages[1] = posts("a", "b", "c")
            feedPages[2] = posts("c", "d", "a")
        }
        val viewModel = viewModel(repo, guest())
        advanceUntilIdle()
        viewModel.loadNext()
        advanceUntilIdle()
        assertEquals(listOf("a", "b", "c", "d"), viewModel.slugs())
    }

    @Test
    fun aPageThatHasNoNextPageEndsTheFeed() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = posts("a", "b"); lastPage = 1 }
        val viewModel = viewModel(repo, guest())
        advanceUntilIdle()
        assertTrue(viewModel.current.endReached)
        viewModel.loadNext()
        advanceUntilIdle()
        assertEquals(1, repo.feedQueries.size, "no request past the last page")
    }

    @Test
    fun anEmptyPageEndsTheFeedEvenThoughTheServerStillSaysThereIsANextOne() = runTest(dispatcher) {

        val repo = FakePostRepository().apply {
            feedPages[1] = posts("a", "b")
            feedPages[2] = emptyList()
        }
        val viewModel = viewModel(repo, guest())
        advanceUntilIdle()
        viewModel.loadNext()
        advanceUntilIdle()
        assertTrue(viewModel.current.endReached)
        assertEquals(listOf("a", "b"), viewModel.slugs())
        viewModel.loadNext()
        advanceUntilIdle()
        assertEquals(2, repo.feedQueries.size, "no third request after an empty page")
    }

    @Test
    fun loadNextWhileAPageIsAlreadyComingIsIgnored() = runTest(dispatcher) {
        val repo = FakePostRepository().apply {
            feedPages[1] = posts("a")
            feedPages[2] = posts("b")
            gate = CompletableDeferred()
        }
        val viewModel = viewModel(repo, guest())
        repo.gate!!.complete(Unit)
        advanceUntilIdle()
        repo.gate = CompletableDeferred()
        viewModel.loadNext()
        viewModel.loadNext()
        viewModel.loadNext()
        runCurrent()
        assertEquals(2, repo.feedQueries.size)
        repo.gate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("a", "b"), viewModel.slugs())
    }

    @Test
    fun loadNextBeforeTheFirstPageHasArrivedDoesNothing() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = posts("a"); gate = CompletableDeferred() }
        val viewModel = viewModel(repo, guest())
        runCurrent()
        viewModel.loadNext()
        runCurrent()
        assertEquals(1, repo.feedQueries.size)
        repo.gate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("a"), viewModel.slugs())
    }

    @Test
    fun refreshKeepsTheListWhileLoadingThenReplacesIt() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = posts("a", "b") }
        val viewModel = viewModel(repo, guest())
        advanceUntilIdle()
        repo.feedPages[1] = posts("x", "a", "b")
        repo.gate = CompletableDeferred()
        viewModel.refresh()
        runCurrent()
        assertTrue(viewModel.current.refreshing)
        assertEquals(listOf("a", "b"), viewModel.slugs(), "the old list stays under the spinner")
        assertEquals(FeedLoadState.Content, viewModel.current.loadState)
        repo.gate!!.complete(Unit)
        advanceUntilIdle()
        assertFalse(viewModel.current.refreshing)
        assertEquals(listOf("x", "a", "b"), viewModel.slugs())
    }

    @Test
    fun refreshCancelsAPageThatIsStillComing() = runTest(dispatcher) {
        val repo = FakePostRepository().apply {
            feedPages[1] = posts("a", "b")
            feedPages[2] = posts("late")
            ignoreCancellation = true
        }
        val viewModel = viewModel(repo, guest())
        advanceUntilIdle()
        val slowPage = CompletableDeferred<Unit>()
        repo.gate = slowPage
        viewModel.loadNext()
        runCurrent()
        assertTrue(viewModel.current.appending)
        repo.gate = null
        repo.feedPages[1] = posts("a2", "b2")
        viewModel.refresh()
        advanceUntilIdle()
        slowPage.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("a2", "b2"), viewModel.slugs())
        assertFalse(viewModel.current.appending)
        assertFalse(viewModel.current.refreshing)
    }

    @Test
    fun afterARefreshPagingStartsAgainFromPageTwoWithoutDuplicates() = runTest(dispatcher) {
        val repo = FakePostRepository().apply {
            feedPages[1] = posts("a", "b")
            feedPages[2] = posts("c")
        }
        val viewModel = viewModel(repo, guest())
        advanceUntilIdle()
        viewModel.loadNext()
        advanceUntilIdle()
        repo.feedPages[1] = posts("a", "b")
        viewModel.refresh()
        advanceUntilIdle()
        assertEquals(listOf("a", "b"), viewModel.slugs())
        viewModel.loadNext()
        advanceUntilIdle()
        assertEquals(listOf("a", "b", "c"), viewModel.slugs())
        assertEquals(listOf(1, 2, 1, 2), repo.feedQueries.map { it.page })
    }

    @Test
    fun refreshWhileTheFirstPageIsStillLoadingIsIgnored() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = posts("a"); gate = CompletableDeferred() }
        val viewModel = viewModel(repo, guest())
        runCurrent()
        viewModel.refresh()
        runCurrent()
        assertEquals(1, repo.feedQueries.size)
        assertFalse(viewModel.current.refreshing)
    }

    @Test
    fun changingTheViewClearsTheListAndLoadsTheNewOneFromPageOne() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = posts("a", "b") }
        val viewModel = viewModel(repo, guest())
        advanceUntilIdle()
        repo.feedPages[1] = posts("hot1")
        repo.gate = CompletableDeferred()
        viewModel.setView(FeedView.Hot)
        runCurrent()
        assertEquals(FeedView.Hot, viewModel.current.view)
        assertEquals(FeedLoadState.Initial, viewModel.current.loadState)
        assertTrue(viewModel.current.items.isEmpty())
        repo.gate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("hot1"), viewModel.slugs())
        val query = repo.feedQueries.last()
        assertEquals(FeedSort.Hot, query.sort)
        assertFalse(query.homepage, "the home page filter belongs to the home page view only")
        assertEquals(1, query.page)
    }

    @Test
    fun theOldQueryAnswerArrivingAfterAViewChangeIsDropped() = runTest(dispatcher) {

        val repo = FakePostRepository().apply { feedPages[1] = posts("old"); ignoreCancellation = true }
        repo.gate = CompletableDeferred()
        val viewModel = viewModel(repo, guest())
        runCurrent()
        val oldGate = repo.gate!!
        repo.gate = null
        repo.feedPages[1] = posts("new")
        viewModel.setView(FeedView.Top)
        advanceUntilIdle()
        oldGate.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("new"), viewModel.slugs())
    }

    private data class ExpectedQuery(
        val sort: FeedSort,
        val period: Period,
        val homepage: Boolean = false,
        val followed: Boolean = false,
        val favorited: Boolean = false,
    )

    @Test
    fun everyViewAsksTheServerForItsOwnQuery() = runTest(dispatcher) {

        val expected = mapOf(
            FeedView.Homepage to ExpectedQuery(FeedSort.Newest, Period.All, homepage = true),
            FeedView.Hot to ExpectedQuery(FeedSort.Hot, Period.Hours24),
            FeedView.Top to ExpectedQuery(FeedSort.MostLiked, Period.Hours24),
            FeedView.Commented to ExpectedQuery(FeedSort.MostCommented, Period.Hours24),
            FeedView.New to ExpectedQuery(FeedSort.Newest, Period.All),
            FeedView.Followed to ExpectedQuery(FeedSort.Newest, Period.All, followed = true),
            FeedView.Saved to ExpectedQuery(FeedSort.Newest, Period.All, favorited = true),
            FeedView.Random to ExpectedQuery(FeedSort.Random, Period.All),
        )
        assertEquals(FeedView.entries.toSet(), expected.keys, "a new view needs a row here")
        val repo = FakePostRepository().apply { feedPages[1] = posts("a") }
        val viewModel = viewModel(repo, loggedIn())
        advanceUntilIdle()
        for (view in FeedView.entries) {
            viewModel.setView(view)
            advanceUntilIdle()
            val query = repo.feedQueries.last()
            assertEquals(
                expected.getValue(view),
                ExpectedQuery(query.sort, query.period, query.homepage, query.followed, query.favorited),
                "$view",
            )
            assertEquals(1, query.page, "$view")
            assertFalse(query.video, "$view: the video filter is not a view")
        }
    }

    @Test
    fun thePeriodReachesTheServerOnlyForTheViewsThatHaveOne() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = posts("a") }
        val viewModel = viewModel(repo, guest())
        advanceUntilIdle()
        viewModel.setPeriod(Period.Month)
        advanceUntilIdle()
        assertEquals(Period.All, repo.feedQueries.last().period)
        viewModel.setView(FeedView.Top)
        advanceUntilIdle()
        assertEquals(Period.Month, repo.feedQueries.last().period)
        viewModel.setView(FeedView.Commented)
        advanceUntilIdle()
        assertEquals(Period.Month, repo.feedQueries.last().period)
        viewModel.setView(FeedView.Hot)
        advanceUntilIdle()
        assertEquals(Period.Hours24, repo.feedQueries.last().period)
        viewModel.setView(FeedView.Random)
        advanceUntilIdle()
        assertEquals(Period.All, repo.feedQueries.last().period)
    }

    @Test
    fun changingThePeriodReloadsOnlyWhereItMatters() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = posts("a") }
        val viewModel = viewModel(repo, guest())
        advanceUntilIdle()
        viewModel.setPeriod(Period.Week)
        advanceUntilIdle()
        assertEquals(1, repo.feedQueries.size)
        viewModel.setView(FeedView.Hot)
        advanceUntilIdle()
        assertEquals(2, repo.feedQueries.size)
        viewModel.setPeriod(Period.Hours6)
        advanceUntilIdle()
        assertEquals(3, repo.feedQueries.size)
        assertEquals(Period.Hours6, repo.feedQueries.last().period)
        viewModel.setPeriod(Period.Hours6)
        advanceUntilIdle()
        assertEquals(3, repo.feedQueries.size, "the same window again is not a change")
    }

    @Test
    fun selectingTheCurrentFilterAgainDoesNotReload() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = posts("a") }
        val viewModel = viewModel(repo, guest())
        advanceUntilIdle()
        viewModel.setView(FeedView.Homepage)
        viewModel.setTags(emptyList())
        viewModel.setTypeFilter(FeedTypeFilter.All)
        advanceUntilIdle()
        assertEquals(1, repo.feedQueries.size)
    }

    @Test
    fun theTypeFilterAsksForThatTypeOnlyInEveryView() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = posts("a") }
        val viewModel = viewModel(repo, guest())
        advanceUntilIdle()
        assertEquals(emptyList(), repo.feedQueries.single().types, "no filter asks for every type")
        viewModel.setTypeFilter(FeedTypeFilter.Link)
        advanceUntilIdle()
        assertEquals(FeedTypeFilter.Link, viewModel.current.typeFilter)
        assertEquals(2, repo.feedQueries.size)
        assertEquals(listOf(PostType.Link), repo.feedQueries.last().types)
        assertTrue(repo.feedQueries.last().homepage, "the znaleziska are those of the home page")
        assertEquals(1, repo.feedQueries.last().page)
        viewModel.setView(FeedView.New)
        advanceUntilIdle()
        assertEquals(listOf(PostType.Link), repo.feedQueries.last().types, "it stays on when the view changes")
        viewModel.setTypeFilter(FeedTypeFilter.Offer)
        advanceUntilIdle()
        assertEquals(listOf(PostType.Offer), repo.feedQueries.last().types)
        viewModel.setTypeFilter(FeedTypeFilter.All)
        advanceUntilIdle()
        assertEquals(emptyList(), repo.feedQueries.last().types)
    }

    @Test
    fun theDrawerLeavesAnExplicitTypePickWhenAnotherEntryIsChosen() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val repo = FakePostRepository().apply { feedPages[1] = posts("a") }
        val viewModel = viewModel(repo, guest(), handle)
        advanceUntilIdle()

        viewModel.showFromMenu(FeedView.Homepage, FeedTypeFilter.Link)
        advanceUntilIdle()
        assertEquals(FeedTypeFilter.Link, viewModel.current.typeChoice)
        assertEquals(listOf(PostType.Link), repo.feedQueries.last().types)
        assertEquals("Link", handle.get<String>("feed_type"), "the pick is remembered across process death")

        val queriesBefore = repo.feedQueries.size
        viewModel.showFromMenu(FeedView.Homepage, null)
        advanceUntilIdle()
        assertNull(viewModel.current.typeChoice)
        assertNull(handle.get<String>("feed_type"), "the saved pick is removed with it")
        assertEquals(queriesBefore + 1, repo.feedQueries.size, "the list starts over")
        assertEquals(emptyList(), repo.feedQueries.last().types)

        viewModel.showFromMenu(FeedView.Homepage, FeedTypeFilter.Link)
        advanceUntilIdle()
        viewModel.showFromMenu(FeedView.Hot, null)
        advanceUntilIdle()
        assertEquals(FeedView.Hot, viewModel.current.view)
        assertNull(viewModel.current.typeChoice)
        assertEquals(emptyList(), repo.feedQueries.last().types)
    }

    @Test
    fun theDrawerChoosingWhatIsAlreadyShownAsksForNothingNew() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = posts("a") }
        val viewModel = viewModel(repo, guest())
        advanceUntilIdle()
        val queries = repo.feedQueries.size
        viewModel.showFromMenu(FeedView.Homepage, null)
        advanceUntilIdle()
        assertEquals(queries, repo.feedQueries.size)
    }

    @Test
    fun theDrawerDropsThePickInFavourOfTheAccountsDefaultKindOfPost() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = posts("a") }
        val prefs = FakeContentPreferences(ContentPreferences.of(AccountSettings(defaultPostType = DefaultPostType.Article)))
        val viewModel = viewModel(repo, guest(), contentPreferences = prefs)
        advanceUntilIdle()
        viewModel.showFromMenu(FeedView.Homepage, FeedTypeFilter.Link)
        advanceUntilIdle()
        assertEquals(listOf(PostType.Link), repo.feedQueries.last().types)
        viewModel.showFromMenu(FeedView.Homepage, null)
        advanceUntilIdle()
        assertNull(viewModel.current.typeChoice)
        assertEquals(FeedTypeFilter.Article, viewModel.current.typeFilter, "the account default shows again, as the chip row's choice")
        assertEquals(listOf(PostType.Article), repo.feedQueries.last().types)
    }

    @Test
    fun tagsAreCleanedAndSentWithTheQuery() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = posts("a") }
        val viewModel = viewModel(repo, guest())
        advanceUntilIdle()
        viewModel.setTags(listOf("##kotlin", " android ", "", "kotlin", "  ", "ko tlin", "bad!tag", "#"))
        advanceUntilIdle()
        assertEquals(listOf("kotlin", "android"), viewModel.current.tags)
        assertEquals(listOf("kotlin", "android"), repo.feedQueries.last().tags)
        assertEquals(1, repo.feedQueries.last().page)
    }

    @Test
    fun theFilterSheetAppliesTagsAndTypeInOneReload() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val repo = FakePostRepository().apply { feedPages[1] = posts("a") }
        val viewModel = viewModel(repo, guest(), handle)
        advanceUntilIdle()
        viewModel.setFilters(listOf("##kotlin", "kotlin", "bad!tag"), FeedTypeFilter.Link, null)
        advanceUntilIdle()
        assertEquals(listOf("kotlin"), viewModel.current.tags)
        assertEquals(FeedTypeFilter.Link, viewModel.current.typeFilter)
        assertEquals(2, repo.feedQueries.size, "one request for both filters, not one each")
        assertEquals(listOf("kotlin"), repo.feedQueries.last().tags)
        assertEquals(listOf(PostType.Link), repo.feedQueries.last().types)
        assertEquals("Link", handle.get<String>("feed_type"), "the pick is the person's own and survives process death")
        assertEquals(arrayListOf("kotlin"), handle.get<ArrayList<String>>("feed_tags"))
    }

    @Test
    fun theFilterSheetAppliedWithoutAChangeAsksForNothing() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val repo = FakePostRepository().apply { feedPages[1] = posts("a") }
        val viewModel = viewModel(repo, guest(), handle)
        advanceUntilIdle()
        viewModel.setFilters(emptyList(), FeedTypeFilter.All, null)
        advanceUntilIdle()
        assertEquals(1, repo.feedQueries.size)
        assertNull(viewModel.current.typeChoice, "an untouched type is not pinned")
        assertNull(handle.get<String>("feed_type"), "and nothing is saved for it")
    }

    @Test
    fun theFilterSheetAppliedForTagsAloneKeepsFollowingTheAccountsDefaultType() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val repo = FakePostRepository().apply { feedPages[1] = posts("a") }
        val prefs = FakeContentPreferences(ContentPreferences.of(AccountSettings(defaultPostType = DefaultPostType.Discussion)))
        val viewModel = viewModel(repo, guest(), handle, contentPreferences = prefs)
        advanceUntilIdle()
        assertEquals(FeedTypeFilter.Discussion, viewModel.current.typeFilter)

        viewModel.setFilters(listOf("kotlin"), FeedTypeFilter.Discussion, null)
        advanceUntilIdle()
        assertNull(viewModel.current.typeChoice, "the default was not the person's pick")
        assertNull(handle.get<String>("feed_type"))
        assertEquals(listOf("kotlin"), repo.feedQueries.last().tags)
        assertEquals(listOf(PostType.Discussion), repo.feedQueries.last().types)

        prefs.flow.value = ContentPreferences.of(AccountSettings(defaultPostType = DefaultPostType.Article))
        advanceUntilIdle()
        assertEquals(FeedTypeFilter.Article, viewModel.current.typeFilter)
        assertEquals(listOf(PostType.Article), repo.feedQueries.last().types)
    }

    @Test
    fun theFilterSheetAppliedBeforeTheAccountsDefaultArrivesFollowsItWhenItDoes() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val repo = FakePostRepository().apply { feedPages[1] = posts("a") }
        val prefs = FakeContentPreferences(ContentPreferences.of(AccountSettings()))
        val viewModel = viewModel(repo, guest(), handle, contentPreferences = prefs)
        advanceUntilIdle()
        viewModel.setFilters(listOf("kotlin"), FeedTypeFilter.All, null)
        advanceUntilIdle()
        assertNull(viewModel.current.typeChoice)
        prefs.flow.value = ContentPreferences.of(AccountSettings(defaultPostType = DefaultPostType.Article))
        advanceUntilIdle()
        assertEquals(FeedTypeFilter.Article, viewModel.current.typeFilter, "the late default is followed: the type was never pinned")
        assertEquals(listOf("kotlin"), viewModel.current.tags)
    }

    @Test
    fun theFilterSheetKeepsAnExistingPickWhenOnlyTheTagsChange() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val repo = FakePostRepository().apply { feedPages[1] = posts("a") }
        val viewModel = viewModel(repo, guest(), handle)
        advanceUntilIdle()
        viewModel.setTypeFilter(FeedTypeFilter.Offer)
        viewModel.setFilters(listOf("kotlin"), FeedTypeFilter.Offer, null)
        advanceUntilIdle()
        assertEquals(FeedTypeFilter.Offer, viewModel.current.typeChoice)
        assertEquals("Offer", handle.get<String>("feed_type"))
    }

    @Test
    fun theFilterSheetPicksATypeOnAViewThatNeedsALogin() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val repo = FakePostRepository().apply { feedPages[1] = posts("a") }
        val viewModel = viewModel(repo, loggedIn(), handle)
        advanceUntilIdle()
        viewModel.setView(FeedView.Followed)
        advanceUntilIdle()
        assertEquals(FeedTypeFilter.All, viewModel.current.typeFilter, "Obserwowane is not narrowed by a default")
        val before = repo.feedQueries.size
        viewModel.setFilters(emptyList(), FeedTypeFilter.Link, null)
        advanceUntilIdle()
        assertEquals(FeedTypeFilter.Link, viewModel.current.typeChoice)
        assertEquals(before + 1, repo.feedQueries.size)
        assertTrue(repo.feedQueries.last().followed)
        assertEquals(listOf(PostType.Link), repo.feedQueries.last().types)
        assertEquals(1, activeFilterCount(viewModel.current.tags, viewModel.current.typeFilter), "the type counts on Obserwowane too")
    }

    @Test
    fun theFilterSheetAppliesACommunityWithTheOtherFiltersInOneReload() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val repo = FakePostRepository().apply { feedPages[1] = posts("a") }
        val viewModel = viewModel(repo, guest(), handle)
        advanceUntilIdle()
        assertNull(repo.feedQueries.last().community)
        viewModel.setFilters(listOf("kotlin"), FeedTypeFilter.All, CommunityPick("memy", "Memy"))
        advanceUntilIdle()
        assertEquals(CommunityPick("memy", "Memy"), viewModel.current.community)
        assertEquals(2, repo.feedQueries.size, "one request for tags and community together")
        assertEquals("memy", repo.feedQueries.last().community)
        assertEquals("memy	Memy	", handle.get<String>("feed_community"), "the choice survives process death")
        assertEquals(2, activeFilterCount(viewModel.current.tags, viewModel.current.typeFilter, viewModel.current.community))
    }

    @Test
    fun aCommunityOnlyChangeReloadsAndRemovingItClearsTheFilter() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val repo = FakePostRepository().apply { feedPages[1] = posts("a") }
        val viewModel = viewModel(repo, guest(), handle)
        advanceUntilIdle()
        viewModel.setFilters(emptyList(), FeedTypeFilter.All, CommunityPick("memy", "Memy"))
        advanceUntilIdle()
        viewModel.setFilters(emptyList(), FeedTypeFilter.All, CommunityPick("memy", "Memy"))
        advanceUntilIdle()
        assertEquals(2, repo.feedQueries.size, "the same community again asks for nothing")
        viewModel.setCommunity(null)
        advanceUntilIdle()
        assertNull(viewModel.current.community)
        assertNull(repo.feedQueries.last().community)
        assertNull(handle.get<String>("feed_community"))
        assertEquals(3, repo.feedQueries.size)
    }

    @Test
    fun theCommunityFilterSurvivesProcessDeath() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val first = viewModel(FakePostRepository().apply { feedPages[1] = posts("a") }, guest(), handle)
        advanceUntilIdle()
        first.setCommunity(CommunityPick("memy", "Memy", listOf("link")))
        advanceUntilIdle()
        val repo = FakePostRepository().apply { feedPages[1] = posts("a") }
        val restored = viewModel(repo, guest(), handle)
        advanceUntilIdle()
        assertEquals(CommunityPick("memy", "Memy", listOf("link")), restored.current.community)
        assertEquals("memy", repo.feedQueries.first().community, "the first request already carries it")
    }

    @Test
    fun filtersSurviveProcessDeath() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val first = FakePostRepository().apply { feedPages[1] = posts("a") }
        val before = viewModel(first, guest(), handle)
        advanceUntilIdle()
        before.setView(FeedView.Commented)
        before.setPeriod(Period.Week)
        before.setTags(listOf("polityka"))
        before.setTypeFilter(FeedTypeFilter.Link)
        advanceUntilIdle()

        val second = FakePostRepository().apply { feedPages[1] = posts("b") }
        val after = viewModel(second, guest(), handle)
        assertEquals(FeedView.Commented, after.current.view)
        assertEquals(Period.Week, after.current.period)
        assertEquals(listOf("polityka"), after.current.tags)
        assertEquals(FeedTypeFilter.Link, after.current.typeFilter)
        advanceUntilIdle()
        val query = second.feedQueries.single()
        assertEquals(FeedSort.MostCommented, query.sort)
        assertEquals(Period.Week, query.period)
        assertEquals(listOf("polityka"), query.tags)
        assertEquals(listOf(PostType.Link), query.types)
    }

    @Test
    fun aGarbledSavedFilterFallsBackToTheDefault() = runTest(dispatcher) {
        val handle = SavedStateHandle(
            mapOf("feed_view" to "NoSuchView", "feed_period" to 7, "feed_tags" to arrayListOf("ok"), "feed_type" to "NoSuchType"),
        )
        val repo = FakePostRepository().apply { feedPages[1] = posts("a") }
        val viewModel = viewModel(repo, guest(), handle)
        assertEquals(FeedView.Homepage, viewModel.current.view)
        assertEquals(Period.Hours24, viewModel.current.period)
        assertEquals(listOf("ok"), viewModel.current.tags)
        assertEquals(FeedTypeFilter.All, viewModel.current.typeFilter)
    }

    @Test
    fun aGuestWhoOpensFollowedOrSavedIsAskedToLogInAndNoRequestIsMade() = runTest(dispatcher) {

        val repo = FakePostRepository().apply { feedPages[1] = posts("a") }
        val viewModel = viewModel(repo, guest())
        advanceUntilIdle()
        assertEquals(1, repo.feedQueries.size)
        for (view in listOf(FeedView.Followed, FeedView.Saved)) {
            viewModel.setView(view)
            advanceUntilIdle()
            assertEquals(view, viewModel.current.view)
            assertTrue(viewModel.current.loginRequired, "$view")
            assertEquals(emptyList(), viewModel.slugs(), "$view: the home page posts are not shown under it")
            assertEquals(1, repo.feedQueries.size, "$view: nothing was asked of the server")
        }
        assertEquals(FeedLoadState.Empty, viewModel.current.shownList.loadState, "the screen draws the prompt in the empty slot")
    }

    @Test
    fun aViewThatNeedsALoginIsNotRequestedWhileTheSessionIsStillUnknown() = runTest(dispatcher) {
        val handle = SavedStateHandle(mapOf("feed_view" to FeedView.Followed.name))
        val repo = FakePostRepository().apply { feedPages[1] = posts("a") }
        val viewModel = viewModel(repo, guestBlocking(), handle)
        advanceUntilIdle()
        assertTrue(viewModel.current.loginRequired)
        assertEquals(emptyList(), repo.feedQueries)
    }

    @Test
    fun loggingInOnAViewThatNeedsItLoadsTheListThenAndNotBefore() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = posts("a") }
        val manager = guestWhoCanLogIn()
        val viewModel = viewModel(repo, manager)
        advanceUntilIdle()
        viewModel.setView(FeedView.Saved)
        advanceUntilIdle()
        assertEquals(1, repo.feedQueries.size)
        repo.feedPages[1] = posts("saved-1", "saved-2")
        manager.login(fakeCredentials)
        advanceUntilIdle()
        assertFalse(viewModel.current.loginRequired)
        assertTrue(repo.feedQueries.last().favorited)
        assertEquals(2, repo.feedQueries.size)
        assertEquals(listOf("saved-1", "saved-2"), viewModel.slugs())
    }

    @Test
    fun loggingOutOnAViewThatNeedsALoginEmptiesItAndAsksForNothing() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = posts("followed-1") }
        val manager = loggedIn()
        val viewModel = viewModel(repo, manager)
        advanceUntilIdle()
        viewModel.setView(FeedView.Followed)
        advanceUntilIdle()
        assertEquals(listOf("followed-1"), viewModel.slugs())
        val asked = repo.feedQueries.size
        manager.logout()
        advanceUntilIdle()
        assertTrue(viewModel.current.loginRequired)
        assertEquals(emptyList(), viewModel.slugs(), "the account that left leaves nothing on the screen")
        assertEquals(asked, repo.feedQueries.size, "a guest's followed=1 would be answered with the general feed")
    }

    @Test
    fun aGuestRestoredIntoFollowedByProcessDeathLoadsItAfterTheLogin() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = posts("followed-1") }
        val manager = guestWhoCanLogIn()
        val handle = SavedStateHandle(mapOf("feed_view" to FeedView.Followed.name))
        val viewModel = viewModel(repo, manager, handle)
        advanceUntilIdle()
        assertEquals(emptyList(), repo.feedQueries)
        manager.login(fakeCredentials)
        advanceUntilIdle()
        assertEquals(FeedView.Followed, viewModel.current.view)
        assertEquals(listOf("followed-1"), viewModel.slugs())
        assertTrue(repo.feedQueries.single().followed)
    }

    private fun saved(vararg slugs: String) = slugs.map { testPost(slug = it, isFavorited = true) }

    @Test
    fun unsavingAPostOnTheSavedViewTakesItOutOfTheListAndCofnijBringsItBack() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = saved("a", "b", "c") }
        val session = loggedIn()
        val harness = InteractionHarness(dispatcher, repo, session)
        val viewModel = viewModel(repo, session, harness = harness)
        advanceUntilIdle()
        viewModel.setView(FeedView.Saved)
        advanceUntilIdle()
        assertEquals(listOf("a", "b", "c"), viewModel.current.shownList.items.map { it.slug })

        viewModel.toggleFavorite("b", wantsFavorited = false) { error("a member is never sent to the login") }
        assertEquals(listOf("a", "c"), viewModel.current.shownList.items.map { it.slug }, "gone in the tap, before the server answered")
        advanceUntilIdle()
        assertEquals(listOf("unfavorite:b"), repo.likeCalls)
        assertEquals(SnackbarText.FavoriteChanged(added = false, slug = "b"), harness.messages.current.value!!.text)

        harness.messages.performAction(harness.messages.current.value!!)
        advanceUntilIdle()
        assertEquals(listOf("a", "b", "c"), viewModel.current.shownList.items.map { it.slug }, "back where it was")
        assertEquals(listOf("unfavorite:b", "favorite:b"), repo.likeCalls)
    }

    @Test
    fun unsavingTheOnlySavedPostShowsTheEmptyList() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = saved("a"); lastPage = 1 }
        val session = loggedIn()
        val harness = InteractionHarness(dispatcher, repo, session)
        val viewModel = viewModel(repo, session, harness = harness)
        advanceUntilIdle()
        viewModel.setView(FeedView.Saved)
        advanceUntilIdle()
        viewModel.toggleFavorite("a", wantsFavorited = false) {}
        advanceUntilIdle()
        assertEquals(FeedLoadState.Empty, viewModel.current.shownList.loadState)
    }

    @Test
    fun otherViewsKeepAPostThePersonJustUnsaved() = runTest(dispatcher) {

        val repo = FakePostRepository().apply { feedPages[1] = saved("a", "b") }
        val session = loggedIn()
        val viewModel = viewModel(repo, session, harness = InteractionHarness(dispatcher, repo, session))
        advanceUntilIdle()
        viewModel.toggleFavorite("a", wantsFavorited = false) {}
        advanceUntilIdle()
        assertEquals(listOf("a", "b"), viewModel.current.shownList.items.map { it.slug })
        assertFalse(viewModel.current.shownList.items.first().card.favorited)
    }

    private fun TestScope.errorKindFor(error: ApiError): FeedError {
        val repo = FakePostRepository().apply { feedFailure = error }
        val viewModel = viewModel(repo, guestBlocking())
        advanceUntilIdle()
        return assertIs<FeedLoadState.Error>(viewModel.current.loadState).kind
    }

    @Test
    fun everyApiErrorTypeHasAKind() = runTest(dispatcher) {
        assertEquals(FeedError.Network, errorKindFor(ApiError.Network(IOException("boom"))))
        assertEquals(FeedError.RateLimited, errorKindFor(ApiError.RateLimited(retryAfter = 30.seconds)))
        assertEquals(FeedError.RateLimited, errorKindFor(ApiError.RateLimited(retryAfter = null)))
        assertEquals(FeedError.Server, errorKindFor(ApiError.Server(503)))
        assertEquals(FeedError.Decoding, errorKindFor(ApiError.Decoding("/posts", "bad")))
        assertEquals(FeedError.Unauthorized, errorKindFor(ApiError.Unauthorized))
        assertEquals(FeedError.Unauthorized, errorKindFor(ApiError.LoginFailed(LoginError.InvalidCredentials)))
        assertEquals(FeedError.NotFound, errorKindFor(ApiError.NotFound))
        assertEquals(FeedError.Forbidden, errorKindFor(ApiError.Forbidden))
        assertEquals(FeedError.Other, errorKindFor(ApiError.Validation("nope")))
    }

    @Test
    fun aFailedFirstLoadShowsTheErrorAndRetryRecovers() = runTest(dispatcher) {
        val repo = FakePostRepository().apply {
            feedPages[1] = posts("a")
            feedFailure = ApiError.Network(IOException("offline"))
        }
        val viewModel = viewModel(repo, guest())
        viewModel.state.test {
            assertEquals(FeedLoadState.Initial, awaitItem().loadState)
            assertEquals(FeedLoadState.Error(FeedError.Network), awaitItem().loadState)
            repo.feedFailure = null
            viewModel.retry()
            assertEquals(FeedLoadState.Initial, awaitItem().loadState, "retry shows the skeleton again")
            val recovered = awaitItem()
            assertEquals(FeedLoadState.Content, recovered.loadState)
            assertEquals(listOf("a"), recovered.items.map { it.slug })
        }
    }

    @Test
    fun aFailedNextPageKeepsTheListAndWaitsForRetryInsteadOfLoopingOnTheError() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = posts("a", "b"); feedPages[2] = posts("c") }
        val viewModel = viewModel(repo, guest())
        advanceUntilIdle()
        repo.feedFailure = ApiError.Server(500)
        viewModel.loadNext()
        advanceUntilIdle()
        assertEquals(FeedError.Server, viewModel.current.appendError)
        assertEquals(listOf("a", "b"), viewModel.slugs())
        assertEquals(FeedLoadState.Content, viewModel.current.loadState)
        assertFalse(viewModel.current.appending)

        viewModel.loadNext()
        viewModel.loadNext()
        advanceUntilIdle()
        assertEquals(2, repo.feedQueries.size)

        repo.feedFailure = null
        viewModel.retry()
        advanceUntilIdle()
        assertNull(viewModel.current.appendError)
        assertEquals(listOf("a", "b", "c"), viewModel.slugs())
    }

    @Test
    fun aFailedRefreshKeepsTheListAndSaysSo() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = posts("a") }
        val viewModel = viewModel(repo, guest())
        advanceUntilIdle()
        repo.feedFailure = ApiError.Network(IOException("offline"))
        viewModel.refresh()
        advanceUntilIdle()
        assertEquals(listOf("a"), viewModel.slugs())
        assertEquals(FeedLoadState.Content, viewModel.current.loadState)
        assertEquals(FeedError.Network, viewModel.current.refreshError)
        assertFalse(viewModel.current.refreshing)

        repo.feedFailure = null
        repo.feedPages[1] = posts("a", "z")
        viewModel.retry()
        advanceUntilIdle()
        assertNull(viewModel.current.refreshError)
        assertEquals(listOf("a", "z"), viewModel.slugs())
    }

    @Test
    fun aSuccessfulRefreshClearsAnEarlierRefreshError() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = posts("a") }
        val viewModel = viewModel(repo, guest())
        advanceUntilIdle()
        repo.feedFailure = ApiError.Server(500)
        viewModel.refresh()
        advanceUntilIdle()
        repo.feedFailure = null
        viewModel.refresh()
        advanceUntilIdle()
        assertNull(viewModel.current.refreshError)
    }

    @Test
    fun aGuestWhoLikesIsSentToTheLoginAndNoRequestIsMade() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = posts("a") }
        val viewModel = viewModel(repo, guest())
        advanceUntilIdle()
        var loginRequests = 0
        viewModel.toggleLike("a", wantsLiked = true) { loginRequests++ }
        advanceUntilIdle()
        assertEquals(1, loginRequests)
        assertEquals(emptyList(), repo.likeCalls)
        assertFalse(viewModel.current.items.single().card.liked, "nothing flipped for a guest")
        assertEquals(3, viewModel.current.items.single().card.likeCount)
    }

    @Test
    fun aLoggedInLikeIsShownAtOnceAndConfirmedByTheServer() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = posts("a"); likeGate = CompletableDeferred() }
        val viewModel = viewModel(repo, loggedIn())
        advanceUntilIdle()
        var loginRequests = 0
        viewModel.toggleLike("a", wantsLiked = true) { loginRequests++ }
        runCurrent()
        val optimistic = viewModel.current.items.single().card
        assertTrue(optimistic.liked, "the heart fills before the server answers")
        assertEquals(4, optimistic.likeCount)
        assertEquals(listOf("like:a"), repo.likeCalls)
        repo.likeGate!!.complete(Unit)
        advanceUntilIdle()
        assertTrue(viewModel.current.items.single().card.liked)
        assertEquals(4, viewModel.current.items.single().card.likeCount)
        assertEquals(0, loginRequests)
    }

    @Test
    fun aFailedLikeRollsTheHeartAndTheCountBack() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = posts("a"); likeResult = ApiResult.Err(ApiError.Network(IOException("offline"))) }
        val viewModel = viewModel(repo, loggedIn())
        advanceUntilIdle()
        viewModel.toggleLike("a", wantsLiked = true) {}
        advanceUntilIdle()
        val card = viewModel.current.items.single().card
        assertFalse(card.liked)
        assertEquals(3, card.likeCount)
    }

    @Test
    fun unlikingGoesThroughUnlike() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = listOf(testPost("a", isLiked = true, numLikes = 10)) }
        val viewModel = viewModel(repo, loggedIn())
        advanceUntilIdle()
        viewModel.toggleLike("a", wantsLiked = false) {}
        advanceUntilIdle()
        assertEquals(listOf("unlike:a"), repo.likeCalls)
        assertFalse(viewModel.current.items.single().card.liked)
        assertEquals(9, viewModel.current.items.single().card.likeCount)
    }

    @Test
    fun aFailedUnlikeRollsBackToLiked() = runTest(dispatcher) {
        val repo = FakePostRepository().apply {
            feedPages[1] = listOf(testPost("a", isLiked = true, numLikes = 10))
            likeResult = ApiResult.Err(ApiError.Server(500))
        }
        val viewModel = viewModel(repo, loggedIn())
        advanceUntilIdle()
        viewModel.toggleLike("a", wantsLiked = false) {}
        advanceUntilIdle()
        assertTrue(viewModel.current.items.single().card.liked)
        assertEquals(10, viewModel.current.items.single().card.likeCount)
    }

    @Test
    fun unlikingAPostTheServerSaysIsNotLikedKeepsItUnliked() = runTest(dispatcher) {
        val repo = FakePostRepository().apply {
            feedPages[1] = listOf(testPost("a", isLiked = true, numLikes = 10))
            likeResult = ApiResult.Err(ApiError.NotFound)
        }
        val viewModel = viewModel(repo, loggedIn())
        advanceUntilIdle()
        viewModel.toggleLike("a", wantsLiked = false) {}
        advanceUntilIdle()
        assertFalse(viewModel.current.items.single().card.liked)
    }

    @Test
    fun likingAPostTheServerAlreadyHasLikedKeepsTheHeart() = runTest(dispatcher) {

        val repo = FakePostRepository().apply { feedPages[1] = posts("a"); likeResult = ApiResult.Err(ApiError.Conflict) }
        val viewModel = viewModel(repo, loggedIn())
        advanceUntilIdle()
        viewModel.toggleLike("a", wantsLiked = true) {}
        advanceUntilIdle()
        assertTrue(viewModel.current.items.single().card.liked)
    }

    @Test
    fun aSecondTapWhileTheFirstIsInFlightIsIgnored() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = posts("a"); likeGate = CompletableDeferred() }
        val viewModel = viewModel(repo, loggedIn())
        advanceUntilIdle()
        viewModel.toggleLike("a", wantsLiked = true) {}
        runCurrent()
        viewModel.toggleLike("a", wantsLiked = false) {}
        runCurrent()
        assertEquals(listOf("like:a"), repo.likeCalls)
        repo.likeGate!!.complete(Unit)
        advanceUntilIdle()
        assertTrue(viewModel.current.items.single().card.liked)
    }

    @Test
    fun likingAPostThatIsNotInTheListDoesNothing() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = posts("a") }
        val viewModel = viewModel(repo, loggedIn())
        advanceUntilIdle()
        viewModel.toggleLike("ghost", wantsLiked = true) {}
        advanceUntilIdle()
        assertEquals(emptyList(), repo.likeCalls)
    }

    @Test
    fun aRolledBackLikeLeavesTheOtherPostsAlone() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = posts("a", "b"); likeResult = ApiResult.Err(ApiError.Server(500)) }
        val viewModel = viewModel(repo, loggedIn())
        advanceUntilIdle()
        val untouched = viewModel.current.items[1]
        viewModel.toggleLike("a", wantsLiked = true) {}
        advanceUntilIdle()
        assertTrue(untouched === viewModel.current.items[1], "the other card keeps its instance, so it does not recompose")
    }

    @Test
    fun relabelRefreshesTheTimeLabelsWithoutAskingTheServer() = runTest(dispatcher) {
        val repo = FakePostRepository().apply {
            feedPages[1] = listOf(
                testPost("fresh", createdAt = Instant.parse("2026-10-04T10:00:00+02:00")),
                testPost("old", createdAt = Instant.parse("2026-09-01T10:00:00+02:00")),
            )
        }
        val viewModel = viewModel(repo, guest())
        advanceUntilIdle()
        assertEquals("2 godz. temu", viewModel.current.items[0].card.timeLabel)
        val oldBefore = viewModel.current.items[1]

        now = Instant.parse("2026-10-04T13:00:00+02:00")
        viewModel.relabel()

        assertEquals("3 godz. temu", viewModel.current.items[0].card.timeLabel)
        assertTrue(oldBefore === viewModel.current.items[1], "a label that did not change keeps its card instance")
        assertEquals(1, repo.feedQueries.size)
    }

    @Test
    fun relabelKeepsLikesAndMasksAsTheyAre() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = listOf(testPost("a", nsfw = true), testPost("b")) }
        val viewModel = viewModel(repo, loggedIn())
        advanceUntilIdle()
        viewModel.toggleLike("b", wantsLiked = true) {}
        advanceUntilIdle()
        now = Instant.parse("2026-10-04T13:00:00+02:00")
        viewModel.relabel()
        assertEquals("Treści 18+", viewModel.current.items[0].card.maskReason)
        assertTrue(viewModel.current.items[1].card.liked)
        assertEquals(4, viewModel.current.items[1].card.likeCount)
    }

    @Test
    fun aSensitivePostIsMaskedUntilRevealed() = runTest(dispatcher) {
        val repo = FakePostRepository().apply {
            feedPages[1] = listOf(testPost("calm"), testPost("spicy", nsfw = true, excerpt = "ukryte"))
        }
        val viewModel = viewModel(repo, guest())
        advanceUntilIdle()
        assertNull(viewModel.current.items[0].card.maskReason)
        assertEquals("Treści 18+", viewModel.current.items[1].card.maskReason)
        assertEquals("", viewModel.current.items[1].card.excerptMarkdown)

        viewModel.reveal("spicy")
        val revealed = viewModel.current.items[1].card
        assertNull(revealed.maskReason)
        assertEquals("ukryte", revealed.excerptMarkdown)
    }

    @Test
    fun revealingKeepsALikeThatWasAlreadyMade() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = listOf(testPost("spicy", nsfw = true)) }
        val viewModel = viewModel(repo, loggedIn())
        advanceUntilIdle()
        viewModel.toggleLike("spicy", wantsLiked = true) {}
        advanceUntilIdle()
        viewModel.reveal("spicy")
        val card = viewModel.current.items.single().card
        assertTrue(card.liked)
        assertEquals(4, card.likeCount)
    }

    @Test
    fun aRevealedPostStaysRevealedAfterARefreshAndAfterProcessDeath() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val repo = FakePostRepository().apply { feedPages[1] = listOf(testPost("spicy", nsfw = true), testPost("other", masked = true)) }
        val viewModel = viewModel(repo, guest(), handle)
        advanceUntilIdle()
        viewModel.reveal("spicy")
        viewModel.refresh()
        advanceUntilIdle()
        assertNull(viewModel.current.items[0].card.maskReason, "revealed survives a refresh")
        assertEquals("Treść ukryta", viewModel.current.items[1].card.maskReason, "another post stays masked")

        val reborn = viewModel(repo, guest(), handle)
        advanceUntilIdle()
        assertNull(reborn.current.items[0].card.maskReason, "revealed survives the process")
        assertEquals("Treść ukryta", reborn.current.items[1].card.maskReason)
    }

    @Test
    fun revealingAPostThatIsNotThereDoesNothing() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = posts("a") }
        val viewModel = viewModel(repo, guest())
        advanceUntilIdle()
        val before = viewModel.current
        viewModel.reveal("ghost")
        assertEquals(before, viewModel.current)
    }

    @Test
    fun loggingInRefreshesTheFeedAndKeepsTheListOnScreenMeanwhile() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = posts("a", "b") }
        val manager = guestWhoCanLogIn()
        val viewModel = viewModel(repo, manager)
        advanceUntilIdle()

        repo.feedPages[1] = listOf(testPost(slug = "a", isLiked = true), testPost(slug = "b"))
        repo.gate = CompletableDeferred()
        manager.login(fakeCredentials)
        runCurrent()
        assertTrue(viewModel.current.refreshing, "a refresh started by the session change")
        assertEquals(listOf("a", "b"), viewModel.slugs(), "the list stays on screen (and its scroll position with it)")
        assertFalse(viewModel.current.items.first().card.liked)
        repo.gate!!.complete(Unit)
        advanceUntilIdle()
        assertFalse(viewModel.current.refreshing)
        assertTrue(viewModel.current.items.first().card.liked, "the personal data came back")
        assertEquals(listOf(1, 1), repo.feedQueries.map { it.page })
    }

    @Test
    fun loggingOutRefreshesTheFeedToo() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = listOf(testPost(slug = "a", isLiked = true)) }
        val manager = loggedIn()
        val viewModel = viewModel(repo, manager)
        advanceUntilIdle()
        assertTrue(viewModel.current.items.single().card.liked)
        repo.feedPages[1] = listOf(testPost(slug = "a", isLiked = false))
        manager.logout()
        advanceUntilIdle()
        assertEquals(2, repo.feedQueries.size)
        assertFalse(viewModel.current.items.single().card.liked, "no stale hearts after logging out")
    }

    @Test
    fun theSessionBeingRestoredAtStartupIsNotAChange() = runTest(dispatcher) {

        val repo = FakePostRepository().apply { feedPages[1] = posts("a") }
        val manager = guestBlocking()
        viewModel(repo, manager)
        advanceUntilIdle()
        manager.restore()
        advanceUntilIdle()
        assertEquals(1, repo.feedQueries.size)
    }

    @Test
    fun aLoginThatFailsChangesNothing() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = posts("a") }
        val manager = guest()
        viewModel(repo, manager)
        advanceUntilIdle()
        manager.login(fakeCredentials)
        advanceUntilIdle()
        assertEquals(1, repo.feedQueries.size)
    }

    @Test
    fun aSessionChangeWhileTheFirstPageIsStillComingRestartsItAndDropsTheStaleAnswer() = runTest(dispatcher) {
        val repo = FakePostRepository().apply {
            feedPages[1] = posts("guest-post")
            gate = CompletableDeferred()
            ignoreCancellation = true
        }
        val manager = guestWhoCanLogIn()
        val viewModel = viewModel(repo, manager)
        runCurrent()
        manager.login(fakeCredentials)
        repo.feedPages[1] = posts("member-post")
        runCurrent()
        assertEquals(2, repo.feedQueries.size, "the first load is started over for the new session")
        repo.gate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("member-post"), viewModel.slugs())
        assertEquals(FeedLoadState.Content, viewModel.current.loadState)
    }

    @Test
    fun aFeedThatFailedToLoadIsLoadedAgainWhenTheSessionChanges() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedFailure = ApiError.Unauthorized }
        val manager = guestWhoCanLogIn()
        val viewModel = viewModel(repo, manager)
        advanceUntilIdle()
        assertIs<FeedLoadState.Error>(viewModel.current.loadState)
        repo.feedFailure = null
        repo.feedPages[1] = posts("a")
        manager.login(fakeCredentials)
        advanceUntilIdle()
        assertEquals(FeedLoadState.Content, viewModel.current.loadState)
        assertEquals(listOf("a"), viewModel.slugs())
    }

    @Test
    fun aFavoriteIsShownOnTheCardAtOnceAndAnnouncedWithAnUndo() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = posts("a") }
        val session = loggedIn()
        val harness = InteractionHarness(dispatcher, repo, session)
        val viewModel = viewModel(repo, session, harness = harness)
        advanceUntilIdle()
        viewModel.toggleFavorite("a", wantsFavorited = true) { error("a member is never sent to the login") }
        assertTrue(viewModel.current.items.single().card.favorited, "the mark is on the card in the tap")
        advanceUntilIdle()
        assertEquals(listOf("favorite:a"), repo.likeCalls)
        assertEquals(SnackbarText.FavoriteChanged(added = true, slug = "a"), harness.messages.current.value!!.text)
    }

    @Test
    fun aFollowIsShownOnTheCard() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = posts("a") }
        val viewModel = viewModel(repo, loggedIn())
        advanceUntilIdle()
        viewModel.toggleFollow("a", wantsFollowed = true) {}
        advanceUntilIdle()
        assertTrue(viewModel.current.items.single().card.followed)
        assertEquals(listOf("follow:a"), repo.likeCalls)
    }

    @Test
    fun aGuestWhoFavoritesOrFollowsIsSentToTheLoginAndNothingIsSent() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = posts("a") }
        val viewModel = viewModel(repo, guest())
        advanceUntilIdle()
        var loginRequests = 0
        viewModel.toggleFavorite("a", wantsFavorited = true) { loginRequests++ }
        viewModel.toggleFollow("a", wantsFollowed = true) { loginRequests++ }
        advanceUntilIdle()
        assertEquals(2, loginRequests)
        assertEquals(emptyList(), repo.likeCalls)
        assertFalse(viewModel.current.items.single().card.favorited)
        assertFalse(viewModel.current.items.single().card.followed)
    }

    @Test
    fun aLikeRefusedBecauseTheSessionEndedIsPutBackAndSendsThePersonToTheLogin() = runTest(dispatcher) {

        val repo = FakePostRepository().apply { feedPages[1] = posts("a"); likeResult = ApiResult.Err(ApiError.Unauthorized) }
        val session = loggedIn()
        val harness = InteractionHarness(dispatcher, repo, session)
        val viewModel = viewModel(repo, session, harness = harness)
        advanceUntilIdle()
        var loginRequests = 0
        viewModel.toggleLike("a", wantsLiked = true) { loginRequests++ }
        advanceUntilIdle()
        assertEquals(1, loginRequests)
        assertFalse(viewModel.current.items.single().card.liked)
        assertEquals(3, viewModel.current.items.single().card.likeCount)
        assertNull(harness.messages.current.value)
    }

    @Test
    fun aFailedLikeRaisesATryAgainSnackbarAndTheRetryLikesAgain() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = posts("a"); likeResult = ApiResult.Err(ApiError.Server(500)) }
        val session = loggedIn()
        val harness = InteractionHarness(dispatcher, repo, session)
        val viewModel = viewModel(repo, session, harness = harness)
        advanceUntilIdle()
        viewModel.toggleLike("a", wantsLiked = true) {}
        advanceUntilIdle()
        val shown = harness.messages.current.value!!
        assertEquals(SnackbarActionLabel.Retry, shown.action!!.label)
        repo.likeResult = ApiResult.Ok(Unit)
        harness.messages.performAction(shown)
        advanceUntilIdle()
        assertTrue(viewModel.current.items.single().card.liked)
        assertEquals(listOf("like:a", "like:a"), repo.likeCalls)
    }

    @Test
    fun aPostWhoseAuthorSwitchedLikesOffIsNotLikedAndTheCardSaysSo() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = listOf(testPost("a", likesEnabled = false, favoritesEnabled = false)) }
        val viewModel = viewModel(repo, loggedIn())
        advanceUntilIdle()
        val card = viewModel.current.items.single().card
        assertFalse(card.likesEnabled)
        assertFalse(card.favoritesEnabled)
        viewModel.toggleLike("a", wantsLiked = true) {}
        viewModel.toggleFavorite("a", wantsFavorited = true) {}
        advanceUntilIdle()
        assertEquals(emptyList(), repo.likeCalls)
    }

    @Test
    fun theFavoriteAndFollowMarksOfAPostComeFromTheServer() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = listOf(testPost("a", isFavorited = true, isFollowed = true)) }
        val viewModel = viewModel(repo, loggedIn())
        advanceUntilIdle()
        assertTrue(viewModel.current.items.single().card.favorited)
        assertTrue(viewModel.current.items.single().card.followed)
    }

    @Test
    fun aRefreshThatWasAskedForBeforeALikeDoesNotUndoIt() = runTest(dispatcher) {

        val repo = FakePostRepository().apply { feedPages[1] = posts("a"); likeGate = CompletableDeferred() }
        val viewModel = viewModel(repo, loggedIn())
        advanceUntilIdle()
        repo.gate = CompletableDeferred()
        viewModel.refresh()
        runCurrent()
        viewModel.toggleLike("a", wantsLiked = true) {}
        runCurrent()
        repo.gate!!.complete(Unit)
        runCurrent()
        assertTrue(viewModel.current.items.single().card.liked, "the stale answer did not take the heart back")
        assertEquals(4, viewModel.current.items.single().card.likeCount)
        repo.likeGate!!.complete(Unit)
        advanceUntilIdle()
        assertTrue(viewModel.current.items.single().card.liked)
    }

    @Test
    fun aPublishedPostMakesTheFeedShowTheNewestFirstWithoutATypeFilter() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = posts("a") }
        val session = loggedIn()
        val harness = InteractionHarness(dispatcher, repo, session)
        val handle = SavedStateHandle().apply {
            set(FeedViewModel.KEY_VIEW, FeedView.Top.name)
            set(FeedViewModel.KEY_TYPE, FeedTypeFilter.Link.name)
        }
        val viewModel = viewModel(repo, session, handle, harness)
        advanceUntilIdle()
        assertEquals(FeedView.Top, viewModel.current.view)
        repo.feedPages[1] = posts("mine", "a")
        harness.interactions.onPostPublished()
        advanceUntilIdle()
        assertEquals(FeedView.New, viewModel.current.view)
        assertEquals(FeedTypeFilter.All, viewModel.current.typeFilter, "a discussion would not show under the znaleziska filter")
        assertEquals(listOf("mine", "a"), viewModel.slugs())
        assertEquals(FeedSort.Newest, repo.feedQueries.last().sort)
        assertEquals(emptyList(), repo.feedQueries.last().types)
    }

    @Test
    fun aPublishedPostRefreshesAFeedThatAlreadyShowsTheNewest() = runTest(dispatcher) {
        val repo = FakePostRepository().apply { feedPages[1] = posts("a") }
        val session = loggedIn()
        val harness = InteractionHarness(dispatcher, repo, session)
        val handle = SavedStateHandle().apply { set(FeedViewModel.KEY_VIEW, FeedView.New.name) }
        val viewModel = viewModel(repo, session, handle, harness)
        advanceUntilIdle()
        repo.feedPages[1] = posts("mine", "a")
        harness.interactions.onPostPublished()
        advanceUntilIdle()
        assertEquals(listOf("mine", "a"), viewModel.slugs())
        assertEquals(2, repo.feedQueries.size)
    }
}
