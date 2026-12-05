package pl.hejtownik.android.community

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.feed.FeedError
import pl.hejtownik.android.settings.InMemoryLocalSettings
import pl.hejtownik.android.settings.LocalSettings
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.Embedded
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.model.Community
import pl.hejtownik.core.model.CommunityCategory
import pl.hejtownik.core.repo.CommunityRepository
import pl.hejtownik.core.repo.CommunitySort
import java.io.IOException
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class FakeCommunityRepository : CommunityRepository {
    val answers = mutableMapOf<Pair<String?, Int>, ApiResult<Page<Community>>>()
    val calls = mutableListOf<Pair<String?, Int>>()

    fun page(vararg communities: Community, number: Int = 1, hasNext: Boolean = true) =
        ApiResult.Ok(Page(page = number, limit = 20, pages = if (hasNext) number + 1 else number, total = 1000, embedded = Embedded(communities.toList())))

    override suspend fun communities(query: String?, category: String?, onlyJoined: Boolean, page: Int, pageSize: Int, sort: CommunitySort?): ApiResult<Page<Community>> {
        calls += query to page
        return answers[query to page] ?: ApiResult.Err(ApiError.NotFound)
    }

    override suspend fun community(slug: String): ApiResult<Community> = ApiResult.Err(ApiError.NotFound)
    override suspend fun categories(): ApiResult<List<CommunityCategory>> = ApiResult.Err(ApiError.NotFound)
    override suspend fun join(slug: String): ApiResult<Unit> = ApiResult.Err(ApiError.NotFound)
    override suspend fun leave(slug: String): ApiResult<Unit> = ApiResult.Err(ApiError.NotFound)
    override suspend fun members(slug: String, page: Int, pageSize: Int) = ApiResult.Err(ApiError.NotFound)
}

@OptIn(ExperimentalCoroutinesApi::class)
class CommunityPickerViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun community(slug: String, vararg types: String) = Community(name = slug.replaceFirstChar { it.uppercase() }, slug = slug, postTypes = types.toList())

    private val repo = FakeCommunityRepository()
    private val CommunityPickerViewModel.slugs get() = state.value.communities.map { it.slug }

    @Test
    fun opensWithTheBiggestCommunities() = runTest(dispatcher) {
        repo.answers[null to 1] = repo.page(community("hydepark"), community("memy"))
        val viewModel = CommunityPickerViewModel(repo, InMemoryLocalSettings())
        assertTrue(viewModel.state.value.loading)
        advanceUntilIdle()
        assertEquals(listOf("hydepark", "memy"), viewModel.slugs)
        assertFalse(viewModel.state.value.loading)
        assertEquals(listOf<Pair<String?, Int>>(null to 1), repo.calls)
    }

    @Test
    fun theDefaultAndTheRecentOnesArePinnedFirstWithoutRepeats() = runTest(dispatcher) {
        repo.answers[null to 1] = repo.page(community("hydepark"))
        val settings = InMemoryLocalSettings(
            LocalSettings(
                defaultCommunity = CommunityPick("sport", "Sport"),
                recentCommunities = listOf(CommunityPick("memy", "Memy"), CommunityPick("sport", "Sport")),
            ),
        )
        val viewModel = CommunityPickerViewModel(repo, settings)
        assertEquals(listOf("sport", "memy"), viewModel.state.value.pinned.map { it.slug })
    }

    @Test
    fun aKindOfPostHidesTheCommunitiesThatDoNotTakeIt() = runTest(dispatcher) {
        repo.answers[null to 1] = repo.page(community("hydepark", "discussion", "link"), community("okazje", "discussion"), community("stare"))
        val settings = InMemoryLocalSettings(LocalSettings(recentCommunities = listOf(CommunityPick("okazje", "Okazje", listOf("discussion")), CommunityPick("memy", "Memy"))))
        val viewModel = CommunityPickerViewModel(repo, settings, requiredType = "link")
        advanceUntilIdle()
        assertEquals(listOf("hydepark", "stare"), viewModel.slugs, "a community without the kinds listed is not known to refuse")
        assertEquals(listOf("memy"), viewModel.state.value.pinned.map { it.slug })
    }

    @Test
    fun typingWaitsForAPauseAndAsksOnceForTheFinalText() = runTest(dispatcher) {
        repo.answers[null to 1] = repo.page(community("hydepark"))
        repo.answers["hyd" to 1] = repo.page(community("hydepark"), community("hydrologia"))
        val viewModel = CommunityPickerViewModel(repo, InMemoryLocalSettings())
        advanceUntilIdle()
        repo.calls.clear()

        viewModel.setQuery("h")
        advanceTimeBy(100)
        viewModel.setQuery("hy")
        advanceTimeBy(100)
        viewModel.setQuery("hyd")
        advanceTimeBy(CommunityPickerViewModel.DEBOUNCE_MILLIS - 1)
        runCurrent()
        assertEquals(emptyList(), repo.calls, "still typing")

        advanceTimeBy(1)
        advanceUntilIdle()
        assertEquals(listOf<Pair<String?, Int>>("hyd" to 1), repo.calls)
        assertEquals(listOf("hydepark", "hydrologia"), viewModel.slugs)
    }

    @Test
    fun clearingTheFieldShowsTheBiggestAgainAtOnce() = runTest(dispatcher) {
        repo.answers[null to 1] = repo.page(community("hydepark"))
        repo.answers["x" to 1] = repo.page(community("xyz"))
        val viewModel = CommunityPickerViewModel(repo, InMemoryLocalSettings())
        advanceUntilIdle()
        viewModel.setQuery("x")
        advanceUntilIdle()
        assertEquals(listOf("xyz"), viewModel.slugs)
        repo.calls.clear()
        viewModel.setQuery("")
        runCurrent()
        assertEquals(listOf<Pair<String?, Int>>(null to 1), repo.calls, "no debounce for an empty field")
        advanceUntilIdle()
        assertEquals(listOf("hydepark"), viewModel.slugs)
    }

    @Test
    fun theNextPageIsAppendedWithoutRepeatsAndAnEmptyPageEndsTheList() = runTest(dispatcher) {
        repo.answers[null to 1] = repo.page(community("a"), community("b"))
        repo.answers[null to 2] = repo.page(community("b"), community("c"), number = 2)
        repo.answers[null to 3] = repo.page(number = 3)
        val viewModel = CommunityPickerViewModel(repo, InMemoryLocalSettings())
        advanceUntilIdle()
        viewModel.loadMore()
        advanceUntilIdle()
        assertEquals(listOf("a", "b", "c"), viewModel.slugs)
        assertFalse(viewModel.state.value.endReached, "the server's page count is capped, so it is not trusted")
        viewModel.loadMore()
        advanceUntilIdle()
        assertTrue(viewModel.state.value.endReached)
        repo.calls.clear()
        viewModel.loadMore()
        advanceUntilIdle()
        assertEquals(emptyList(), repo.calls, "nothing after the end")
    }

    @Test
    fun aFailureIsAKindAndRetryLoadsAgain() = runTest(dispatcher) {
        repo.answers[null to 1] = ApiResult.Err(ApiError.Network(IOException("offline")))
        val viewModel = CommunityPickerViewModel(repo, InMemoryLocalSettings())
        advanceUntilIdle()
        assertEquals(FeedError.Network, viewModel.state.value.error)
        assertTrue(viewModel.slugs.isEmpty())

        repo.answers[null to 1] = repo.page(community("hydepark"))
        viewModel.retry()
        advanceUntilIdle()
        assertNull(viewModel.state.value.error)
        assertEquals(listOf("hydepark"), viewModel.slugs)
    }

    @Test
    fun anAnswerToOlderTextNeverReplacesANewerOne() = runTest(dispatcher) {
        repo.answers[null to 1] = repo.page(community("hydepark"))
        repo.answers["a" to 1] = repo.page(community("stara"))
        repo.answers["ab" to 1] = repo.page(community("nowa"))
        val viewModel = CommunityPickerViewModel(repo, InMemoryLocalSettings())
        advanceUntilIdle()
        viewModel.setQuery("a")
        advanceTimeBy(CommunityPickerViewModel.DEBOUNCE_MILLIS)
        viewModel.setQuery("ab")
        advanceUntilIdle()
        assertEquals(listOf("nowa"), viewModel.slugs)
    }

    @Test
    fun retryAfterAFailedSearchReloadsPageOneOfTheCurrentQueryNotTheNextPageOfTheOldList() = runTest(dispatcher) {
        repo.answers[null to 1] = repo.page(community("hydepark"), community("memy"))
        repo.answers[null to 2] = repo.page(community("stara-druga-strona"), number = 2)
        val viewModel = CommunityPickerViewModel(repo, InMemoryLocalSettings())
        advanceUntilIdle()
        assertEquals(listOf("hydepark", "memy"), viewModel.slugs)

        repo.answers["kot" to 1] = ApiResult.Err(ApiError.Network(IOException("offline")))
        viewModel.setQuery("kot")
        advanceUntilIdle()
        assertEquals(FeedError.Network, viewModel.state.value.error)
        assertEquals(emptyList(), viewModel.slugs, "the list of the old query is gone")

        repo.calls.clear()
        repo.answers["kot" to 1] = repo.page(community("kotki"))
        viewModel.retry()
        advanceUntilIdle()
        assertEquals(listOf<Pair<String?, Int>>("kot" to 1), repo.calls)
        assertEquals(listOf("kotki"), viewModel.slugs)
        assertNull(viewModel.state.value.error)
    }

    @Test
    fun thePinnedCommunitiesFollowTheSettingsSoANewDefaultIsFirstWhenTheSheetIsOpenedAgain() = runTest(dispatcher) {
        repo.answers[null to 1] = repo.page(community("hydepark"))
        val settings = InMemoryLocalSettings(LocalSettings(defaultCommunity = CommunityPick("a", "A")))
        val viewModel = CommunityPickerViewModel(repo, settings)
        advanceUntilIdle()
        assertEquals(listOf("a"), viewModel.state.value.pinned.map { it.slug })

        settings.update { it.copy(defaultCommunity = CommunityPick("b", "B")) }
        advanceUntilIdle()
        assertEquals("b", viewModel.state.value.pinned.first().slug)

        settings.update { it.afterPostingIn(CommunityPick("c", "C")) }
        advanceUntilIdle()
        assertEquals(listOf("b", "c"), viewModel.state.value.pinned.map { it.slug })
    }
}
