package pl.hejtownik.android.feed

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.detail.guestSession
import pl.hejtownik.android.detail.loggedInSession
import pl.hejtownik.android.interact.InteractionHarness
import pl.hejtownik.android.settings.HomeChoice
import pl.hejtownik.android.settings.InMemoryLocalSettings
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.model.AccountSettings
import pl.hejtownik.core.model.DefaultPostType
import pl.hejtownik.core.model.DefaultSort
import pl.hejtownik.core.model.PostType
import pl.hejtownik.core.repo.FeedSort
import pl.hejtownik.core.repo.Period
import java.time.ZoneId
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class FeedHomeAndContentTest {

    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(
        posts: FakePostRepository,
        session: SessionManager,
        handle: SavedStateHandle = SavedStateHandle(),
        local: InMemoryLocalSettings = InMemoryLocalSettings(),
        content: ContentPreferencesSource = ContentPreferencesSource.None,
    ) = FeedViewModel(
        posts = posts,
        sessionManager = session,
        interactions = InteractionHarness(dispatcher, posts, session).interactions,
        strings = TestFeedStrings,
        savedState = handle,
        localSettings = local,
        contentPreferences = content,
        zone = { ZoneId.of("Europe/Warsaw") },
    )

    private fun repo() = FakePostRepository().apply { feedPages[1] = listOf(testPost(slug = "a")) }

    private val FeedViewModel.current get() = state.value

    @Test
    fun theHomeViewTheMemberChoseIsTheFirstOneOnLaunch() = runTest(dispatcher) {
        val repo = repo()
        val local = InMemoryLocalSettings().apply { update { it.copy(homeView = HomeChoice.Random) } }
        val viewModel = viewModel(repo, loggedInSession(dispatcher), local = local)
        advanceUntilIdle()
        assertEquals(FeedView.Random, viewModel.current.view)
        assertEquals(1, repo.feedQueries.size, "the first request is already the chosen view's")
        assertEquals(FeedSort.Random, repo.feedQueries.single().sort)
    }

    @Test
    fun znaleziskaAsTheHomeViewAreTheNewestPostsUnderTheLinkFilter() = runTest(dispatcher) {
        val repo = repo()
        val local = InMemoryLocalSettings().apply { update { it.copy(homeView = HomeChoice.Links) } }
        val viewModel = viewModel(repo, guestSession(dispatcher), local = local)
        advanceUntilIdle()
        assertEquals(FeedView.New, viewModel.current.view)
        assertEquals(FeedTypeFilter.Link, viewModel.current.typeFilter, "the chip shows what the list is")
        assertEquals(listOf(PostType.Link), repo.feedQueries.single().types)
    }

    @Test
    fun aGuestWhoChoseFollowedStartsOnTheHomePageNotOnAPromptToLogIn() = runTest(dispatcher) {
        val local = InMemoryLocalSettings().apply { update { it.copy(homeView = HomeChoice.Followed) } }
        val viewModel = viewModel(repo(), guestSession(dispatcher), local = local)
        advanceUntilIdle()
        assertEquals(FeedView.Homepage, viewModel.current.view)
        assertFalse(viewModel.current.loginRequired)
    }

    @Test
    fun aViewTheRestoredStateRemembersBeatsTheHomeChoice() = runTest(dispatcher) {
        val local = InMemoryLocalSettings().apply { update { it.copy(homeView = HomeChoice.Random) } }
        val handle = SavedStateHandle().apply { set(FeedViewModel.KEY_VIEW, FeedView.Top.name) }
        val viewModel = viewModel(repo(), guestSession(dispatcher), handle, local)
        advanceUntilIdle()
        assertEquals(FeedView.Top, viewModel.current.view)
    }

    @Test
    fun theAccountsDefaultSortIsTheHomeViewWhenTheChoiceFollowsTheAccount() = runTest(dispatcher) {
        val repo = repo()
        val content = FakeContentPreferences(ContentPreferences.of(AccountSettings(defaultSort = DefaultSort.Top7d)))
        val viewModel = viewModel(repo, loggedInSession(dispatcher), content = content)
        advanceUntilIdle()
        assertEquals(FeedView.Top, viewModel.current.view)
        assertEquals(Period.Week, viewModel.current.shownPeriod)
        assertEquals(FeedSort.MostLiked, repo.feedQueries.single().sort)
        assertEquals(Period.Week, repo.feedQueries.single().period)
    }

    @Test
    fun nothingIsRequestedUntilTheMembersAccountSettingsAreSettledThenTheFirstRequestCarriesThem() = runTest(dispatcher) {
        val repo = repo()
        val content = FakeContentPreferences(ContentPreferences.Loading)
        val viewModel = viewModel(repo, loggedInSession(dispatcher), content = content)
        advanceUntilIdle()
        assertEquals(0, repo.feedQueries.size)

        content.flow.value = ContentPreferences.of(AccountSettings(showNsfw = true, showControversial = false, showWarContent = false, defaultSort = DefaultSort.New))
        advanceUntilIdle()
        val query = repo.feedQueries.single()
        assertEquals(true, query.showNsfw)
        assertEquals(false, query.showControversial)
        assertEquals(false, query.showWarContent)
        assertEquals(FeedView.New, viewModel.current.view)
        assertEquals(listOf("a"), viewModel.current.items.map { it.slug })
    }

    @Test
    fun aChangeOfAContentSettingReloadsTheListWithTheNewFlags() = runTest(dispatcher) {
        val repo = repo()
        val content = FakeContentPreferences(ContentPreferences.of(AccountSettings(showNsfw = false)))
        val viewModel = viewModel(repo, loggedInSession(dispatcher), content = content)
        advanceUntilIdle()
        assertEquals(false, repo.feedQueries.last().showNsfw)

        content.flow.value = ContentPreferences.of(AccountSettings(showNsfw = true))
        advanceUntilIdle()
        assertEquals(2, repo.feedQueries.size)
        assertEquals(true, repo.feedQueries.last().showNsfw)
        assertEquals(listOf("a"), viewModel.current.items.map { it.slug })
    }

    @Test
    fun aChangeThatDoesNotTouchTheFeedReloadsNothing() = runTest(dispatcher) {
        val repo = repo()
        val content = FakeContentPreferences(ContentPreferences.of(AccountSettings(showNsfw = false)))
        viewModel(repo, loggedInSession(dispatcher), content = content)
        advanceUntilIdle()
        content.flow.value = ContentPreferences.of(AccountSettings(showNsfw = false, subscribeNewsletter = true))
        advanceUntilIdle()
        assertEquals(1, repo.feedQueries.size)
    }

    @Test
    fun aGuestsFeedCarriesNoContentFlags() = runTest(dispatcher) {
        val repo = repo()
        viewModel(repo, guestSession(dispatcher))
        advanceUntilIdle()
        val query = repo.feedQueries.single()
        assertNull(query.showNsfw)
        assertNull(query.showControversial)
        assertNull(query.showWarContent)
    }

    @Test
    fun choosingAnotherHomeViewInSettingsSwitchesTheOpenFeedAtOnce() = runTest(dispatcher) {
        val repo = repo()
        val local = InMemoryLocalSettings()
        val viewModel = viewModel(repo, loggedInSession(dispatcher), local = local)
        advanceUntilIdle()
        viewModel.setView(FeedView.Top)
        advanceUntilIdle()

        local.update { it.copy(homeView = HomeChoice.Hot) }
        advanceUntilIdle()
        assertEquals(FeedView.Hot, viewModel.current.view)
        assertEquals(FeedSort.Hot, repo.feedQueries.last().sort)
    }

    @Test
    fun aViewThePersonPickedIsNotReplacedWhenTheAccountsDefaultSortChanges() = runTest(dispatcher) {
        val content = FakeContentPreferences(ContentPreferences.of(AccountSettings(defaultSort = DefaultSort.Hot24h)))
        val viewModel = viewModel(repo(), loggedInSession(dispatcher), content = content)
        advanceUntilIdle()
        viewModel.setView(FeedView.Random)
        advanceUntilIdle()

        content.flow.value = ContentPreferences.of(AccountSettings(defaultSort = DefaultSort.New))
        advanceUntilIdle()
        assertEquals(FeedView.Random, viewModel.current.view)
    }

    private fun articlesByDefault() =
        FakeContentPreferences(ContentPreferences.of(AccountSettings(defaultPostType = DefaultPostType.Article)))

    @Test
    fun theTypeFilterOpensOnTheAccountsDefaultKindOfPostAndTheChipShowsIt() = runTest(dispatcher) {
        val repo = repo()
        val viewModel = viewModel(repo, loggedInSession(dispatcher), content = articlesByDefault())
        advanceUntilIdle()
        assertEquals(FeedTypeFilter.Article, viewModel.current.typeFilter, "never Wszystko while the list is filtered by the default")
        assertEquals(listOf(PostType.Article), repo.feedQueries.single().types)
    }

    @Test
    fun aDefaultThatArrivesLaterMovesTheChipAndTheListTogether() = runTest(dispatcher) {
        val repo = repo()
        val content = FakeContentPreferences(ContentPreferences.Loading)
        val viewModel = viewModel(repo, loggedInSession(dispatcher), content = content)
        advanceUntilIdle()
        assertEquals(0, repo.feedQueries.size)
        content.flow.value = ContentPreferences.of(AccountSettings(defaultPostType = DefaultPostType.Discussion))
        advanceUntilIdle()
        assertEquals(FeedTypeFilter.Discussion, viewModel.current.typeFilter)
        assertEquals(listOf(PostType.Discussion), repo.feedQueries.single().types)
    }

    @Test
    fun wszystkoChosenOnPurposeSendsNoTypeEvenWithADefault() = runTest(dispatcher) {
        val repo = repo()
        val viewModel = viewModel(repo, loggedInSession(dispatcher), content = articlesByDefault())
        advanceUntilIdle()
        viewModel.setTypeFilter(FeedTypeFilter.All)
        advanceUntilIdle()
        assertEquals(FeedTypeFilter.All, viewModel.current.typeFilter)
        assertEquals(emptyList(), repo.feedQueries.last().types)
        assertEquals(2, repo.feedQueries.size)
    }

    @Test
    fun anExplicitFilterBeatsTheDefaultAndStaysWhenTheAccountChangesItsDefault() = runTest(dispatcher) {
        val repo = repo()
        val content = articlesByDefault()
        val viewModel = viewModel(repo, loggedInSession(dispatcher), content = content)
        advanceUntilIdle()
        viewModel.setTypeFilter(FeedTypeFilter.Link)
        advanceUntilIdle()
        assertEquals(listOf(PostType.Link), repo.feedQueries.last().types)
        content.flow.value = ContentPreferences.of(AccountSettings(defaultPostType = DefaultPostType.Discussion))
        advanceUntilIdle()
        assertEquals(FeedTypeFilter.Link, viewModel.current.typeFilter)
        assertEquals(listOf(PostType.Link), repo.feedQueries.last().types)
    }

    @Test
    fun choosingTheKindTheDefaultAlreadyShowsIsRememberedAndAsksForNothingNew() = runTest(dispatcher) {
        val repo = repo()
        val content = articlesByDefault()
        val viewModel = viewModel(repo, loggedInSession(dispatcher), content = content)
        advanceUntilIdle()
        viewModel.setTypeFilter(FeedTypeFilter.Article)
        advanceUntilIdle()
        assertEquals(1, repo.feedQueries.size)
        content.flow.value = ContentPreferences.of(AccountSettings(defaultPostType = DefaultPostType.Discussion))
        advanceUntilIdle()
        assertEquals(FeedTypeFilter.Article, viewModel.current.typeFilter, "now it is the person's own pick, not the default's")
    }

    @Test
    fun theDefaultDoesNotNarrowFollowedAndSavedAndTheChipSaysAll() = runTest(dispatcher) {
        val repo = repo()
        val viewModel = viewModel(repo, loggedInSession(dispatcher), content = articlesByDefault())
        advanceUntilIdle()
        viewModel.setView(FeedView.Followed)
        advanceUntilIdle()
        assertEquals(FeedTypeFilter.All, viewModel.current.typeFilter)
        assertEquals(emptyList(), repo.feedQueries.last().types)
        assertTrue(repo.feedQueries.last().followed)
        viewModel.setView(FeedView.New)
        advanceUntilIdle()
        assertEquals(listOf(PostType.Article), repo.feedQueries.last().types, "back on a view the default applies to")
    }

    @Test
    fun anExplicitAllSurvivesProcessDeathAgainstTheDefault() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val before = viewModel(repo(), loggedInSession(dispatcher), handle, content = articlesByDefault())
        advanceUntilIdle()
        before.setTypeFilter(FeedTypeFilter.All)
        advanceUntilIdle()
        val repo = repo()
        val after = viewModel(repo, loggedInSession(dispatcher), handle, content = articlesByDefault())
        advanceUntilIdle()
        assertEquals(FeedTypeFilter.All, after.current.typeFilter)
        assertEquals(emptyList(), repo.feedQueries.single().types)
    }

    @Test
    fun theZnaleziskaHomeChoiceIsAnExplicitFilterThatBeatsTheDefault() = runTest(dispatcher) {
        val repo = repo()
        val local = InMemoryLocalSettings().apply { update { it.copy(homeView = HomeChoice.Links) } }
        val viewModel = viewModel(repo, loggedInSession(dispatcher), local = local, content = articlesByDefault())
        advanceUntilIdle()
        assertEquals(FeedTypeFilter.Link, viewModel.current.typeFilter)
        assertEquals(listOf(PostType.Link), repo.feedQueries.single().types)
    }

    private fun articlesAndHot24h() =
        FakeContentPreferences(ContentPreferences.of(AccountSettings(defaultPostType = DefaultPostType.Article, defaultSort = DefaultSort.Hot24h)))

    private fun newByDefaultSort() =
        ContentPreferences.of(AccountSettings(defaultPostType = DefaultPostType.Article, defaultSort = DefaultSort.New))

    @Test
    fun aTypeThePersonPickedSurvivesALateChangeOfTheAccountsDefaultSort() = runTest(dispatcher) {
        val repo = repo()
        val handle = SavedStateHandle()
        val content = articlesAndHot24h()
        val viewModel = viewModel(repo, loggedInSession(dispatcher), handle, content = content)
        advanceUntilIdle()
        viewModel.setTypeFilter(FeedTypeFilter.Link)
        advanceUntilIdle()

        content.flow.value = newByDefaultSort()
        advanceUntilIdle()
        assertEquals(FeedView.New, viewModel.current.view, "the account's sort still decides the view")
        assertEquals(FeedTypeFilter.Link, viewModel.current.typeChoice)
        assertEquals(FeedTypeFilter.Link.name, handle.get<String>(FeedViewModel.KEY_TYPE))
        assertEquals(listOf(PostType.Link), repo.feedQueries.last().types)
    }

    @Test
    fun anExplicitWszystkoSurvivesALateChangeOfTheAccountsDefaultSort() = runTest(dispatcher) {
        val repo = repo()
        val handle = SavedStateHandle()
        val content = articlesAndHot24h()
        val viewModel = viewModel(repo, loggedInSession(dispatcher), handle, content = content)
        advanceUntilIdle()
        viewModel.setTypeFilter(FeedTypeFilter.All)
        advanceUntilIdle()

        content.flow.value = newByDefaultSort()
        advanceUntilIdle()
        assertEquals(FeedView.New, viewModel.current.view)
        assertEquals(FeedTypeFilter.All, viewModel.current.typeChoice)
        assertEquals(FeedTypeFilter.All.name, handle.get<String>(FeedViewModel.KEY_TYPE))
        assertEquals(emptyList(), repo.feedQueries.last().types)
    }

    @Test
    fun theZnaleziskaFilterOfTheHomeChoiceIsRememberedWhenThePersonSwitchesView() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val local = InMemoryLocalSettings().apply { update { it.copy(homeView = HomeChoice.Links) } }
        val viewModel = viewModel(repo(), guestSession(dispatcher), handle, local)
        advanceUntilIdle()
        viewModel.setView(FeedView.Top)
        advanceUntilIdle()
        assertEquals(FeedTypeFilter.Link.name, handle.get<String>(FeedViewModel.KEY_TYPE))

        val repo = repo()
        val after = viewModel(repo, guestSession(dispatcher), handle, local)
        advanceUntilIdle()
        assertEquals(FeedView.Top, after.current.view)
        assertEquals(FeedTypeFilter.Link, after.current.typeFilter)
        assertEquals(listOf(PostType.Link), repo.feedQueries.single().types)
    }

    @Test
    fun changingTheHomeChoiceFromZnaleziskaToAnotherOneResetsTheTypePick() = runTest(dispatcher) {
        val repo = repo()
        val handle = SavedStateHandle()
        val local = InMemoryLocalSettings().apply { update { it.copy(homeView = HomeChoice.Links) } }
        val viewModel = viewModel(repo, loggedInSession(dispatcher), handle, local)
        advanceUntilIdle()
        assertEquals(FeedTypeFilter.Link, viewModel.current.typeFilter)

        local.update { it.copy(homeView = HomeChoice.Hot) }
        advanceUntilIdle()
        assertEquals(FeedView.Hot, viewModel.current.view)
        assertNull(viewModel.current.typeChoice)
        assertNull(handle.get<String>(FeedViewModel.KEY_TYPE))
        assertEquals(emptyList(), repo.feedQueries.last().types)
    }

    @Test
    fun aGuestRestoredWithATypeButNoViewKeepsTheTypeOnTheHomePage() = runTest(dispatcher) {
        val handle = SavedStateHandle().apply { set(FeedViewModel.KEY_TYPE, FeedTypeFilter.Link.name) }
        val repo = repo()
        val viewModel = viewModel(repo, guestSession(dispatcher), handle)
        advanceUntilIdle()
        assertEquals(FeedView.Homepage, viewModel.current.view)
        assertEquals(FeedTypeFilter.Link, viewModel.current.typeFilter)
        assertEquals(listOf(PostType.Link), repo.feedQueries.single().types)
    }

    @Test
    fun aNewDefaultKindOfPostReloadsNothingWhereItDoesNotChangeTheRequest() = runTest(dispatcher) {
        val repo = repo()
        val content = articlesByDefault()
        val viewModel = viewModel(repo, loggedInSession(dispatcher), content = content)
        advanceUntilIdle()
        viewModel.setTypeFilter(FeedTypeFilter.Link)
        advanceUntilIdle()
        val asked = repo.feedQueries.size

        content.flow.value = ContentPreferences.of(AccountSettings(defaultPostType = DefaultPostType.Discussion))
        advanceUntilIdle()
        assertEquals(asked, repo.feedQueries.size, "an explicit pick is not touched by the default")

        viewModel.setView(FeedView.Followed)
        advanceUntilIdle()
        val askedOnFollowed = repo.feedQueries.size
        content.flow.value = ContentPreferences.of(AccountSettings(defaultPostType = DefaultPostType.Article))
        advanceUntilIdle()
        assertEquals(askedOnFollowed, repo.feedQueries.size, "followed ignores the default")
    }
}
