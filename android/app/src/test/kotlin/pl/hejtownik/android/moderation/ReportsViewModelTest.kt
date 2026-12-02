package pl.hejtownik.android.moderation

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.android.feed.FeedLoadState
import pl.hejtownik.android.profile.toViewerAccount
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.Embedded
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.model.Account
import pl.hejtownik.core.model.ModeratorLevel
import pl.hejtownik.core.model.Report
import pl.hejtownik.core.model.ReportStatus
import pl.hejtownik.core.repo.ModerationRepository
import pl.hejtownik.core.repo.ReportFilter
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class ReportsViewModelTest {

    private class FakeModeration : ModerationRepository {
        val calls = mutableListOf<Pair<ReportFilter, Int>>()
        var failure: ApiError? = null
        var pages = 1
        val byStatus = mutableMapOf<ReportStatus?, List<Report>>()

        override suspend fun reports(filter: ReportFilter, page: Int): ApiResult<Page<Report>> {
            calls += filter to page
            failure?.let { return ApiResult.Err(it) }
            val wanted = filter.source?.wire
            val items = (byStatus[filter.status] ?: emptyList()).filter { wanted == null || it.source == wanted }
            return ApiResult.Ok(Page(page = page, limit = 20, pages = pages, total = items.size, embedded = Embedded(items)))
        }

        override suspend fun report(uuid: String): ApiResult<Report> = ApiResult.Err(ApiError.NotFound)
    }

    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun report(uuid: String, identifier: String, status: String, source: String = "user", decided: String? = null, reason: String = "spam-flood") =
        Report(uuid = uuid, reason = reason, type = "post", identifier = identifier, status = status, source = source, decidedAt = decided?.let(Instant::parse))

    private fun moderatorStore() = ViewerStore().also { it.setAccount(Account(username = "mod", roles = listOf("ROLE_MODERATOR_1")).toViewerAccount()) }

    @Test
    fun pendingTabGroupsReportsByContent() = runTest(dispatcher) {
        val repo = FakeModeration().apply {
            byStatus[ReportStatus.Pending] = listOf(report("1", "a", "pending"), report("2", "a", "pending", reason = "other"), report("3", "b", "pending"))
        }
        val vm = ReportsViewModel(repo, moderatorStore())
        advanceUntilIdle()
        val s = vm.state.value
        assertEquals(FeedLoadState.Content, s.loadState)
        assertEquals(listOf("post:a", "post:b"), s.groups.map { it.key })
        assertEquals(2, s.groups[0].reports.size)
        assertEquals(ReportStatus.Pending, repo.calls.single().first.status)
    }

    @Test
    fun autoModeratorTabAsksForTheBotSource() = runTest(dispatcher) {
        val repo = FakeModeration().apply {
            byStatus[ReportStatus.Pending] = listOf(report("1", "a", "pending"), report("2", "b", "pending", source = "automoderator"))
        }
        val vm = ReportsViewModel(repo, moderatorStore())
        advanceUntilIdle()
        vm.selectTab(ReportsTab.Automoderator)
        advanceUntilIdle()
        assertEquals(listOf("post:b"), vm.state.value.groups.map { it.key })
        assertEquals("automoderator", repo.calls.last().first.source?.wire)
    }

    @Test
    fun decidedTabMergesResolvedAndRejectedNewestFirst() = runTest(dispatcher) {
        val repo = FakeModeration().apply {
            byStatus[ReportStatus.Resolved] = listOf(report("old", "a", "resolved", decided = "2026-11-01T10:00:00+01:00"))
            byStatus[ReportStatus.Rejected] = listOf(report("new", "b", "rejected", decided = "2026-11-02T10:00:00+01:00"))
        }
        val vm = ReportsViewModel(repo, moderatorStore())
        advanceUntilIdle()
        vm.selectTab(ReportsTab.Decided)
        advanceUntilIdle()
        assertEquals(listOf("post:b", "post:a"), vm.state.value.groups.map { it.key })
        assertEquals(setOf(ReportStatus.Resolved, ReportStatus.Rejected), repo.calls.takeLast(2).map { it.first.status }.toSet())
    }

    @Test
    fun emptyQueueIsTheEmptyState() = runTest(dispatcher) {
        val vm = ReportsViewModel(FakeModeration(), moderatorStore())
        advanceUntilIdle()
        assertEquals(FeedLoadState.Empty, vm.state.value.loadState)
    }

    @Test
    fun pagingAppendsTheNextPageWithoutDuplicates() = runTest(dispatcher) {
        val repo = FakeModeration().apply {
            pages = 2
            byStatus[ReportStatus.Pending] = listOf(report("1", "a", "pending"))
        }
        val vm = ReportsViewModel(repo, moderatorStore())
        advanceUntilIdle()
        assertTrue(vm.state.value.hasMore)
        repo.byStatus[ReportStatus.Pending] = listOf(report("1", "a", "pending"), report("2", "c", "pending"))
        repo.pages = 2
        vm.loadMore()
        advanceUntilIdle()
        assertEquals(2, repo.calls.last().second)
        assertEquals(listOf("post:a", "post:c"), vm.state.value.groups.map { it.key })
        assertEquals(2, vm.state.value.groups.sumOf { it.reports.size }, "the repeated report is not doubled")
    }

    @Test
    fun forbiddenIsUnavailableAndHidesTheFeatureWithoutLoggingOut() = runTest(dispatcher) {
        val store = moderatorStore()
        val repo = FakeModeration().apply { failure = ApiError.Forbidden }
        val vm = ReportsViewModel(repo, store)
        advanceUntilIdle()
        assertTrue(vm.state.value.unavailable)
        assertEquals(ModeratorLevel.User, store.moderatorLevel.value)
    }

    @Test
    fun unauthorizedIsUnavailableButKeepsTheRole() = runTest(dispatcher) {
        val store = moderatorStore()
        val vm = ReportsViewModel(FakeModeration().apply { failure = ApiError.Unauthorized }, store)
        advanceUntilIdle()
        assertTrue(vm.state.value.unavailable)
        assertEquals(ModeratorLevel.Moderator1, store.moderatorLevel.value)
    }

    @Test
    fun otherErrorsAreRetryable() = runTest(dispatcher) {
        val repo = FakeModeration().apply { failure = ApiError.Server(500) }
        val vm = ReportsViewModel(repo, moderatorStore())
        advanceUntilIdle()
        assertFalse(vm.state.value.unavailable)
        assertTrue(vm.state.value.loadState is FeedLoadState.Error)
        repo.failure = null
        repo.byStatus[ReportStatus.Pending] = listOf(report("1", "a", "pending"))
        vm.retry()
        advanceUntilIdle()
        assertEquals(FeedLoadState.Content, vm.state.value.loadState)
    }

    @Test
    fun groupViewModelLoadsAllReportsOfOneContent() = runTest(dispatcher) {
        val repo = FakeModeration().apply {
            byStatus[null] = listOf(report("1", "a", "pending"), report("2", "a", "resolved"))
        }
        val vm = ReportGroupViewModel("post", "a", repo, moderatorStore())
        advanceUntilIdle()
        assertEquals(2, vm.state.value.group?.reports?.size)
        assertEquals("a", repo.calls.single().first.identifier)
        assertEquals(50, repo.calls.single().first.limit)
    }
}
