package pl.hejtownik.android.moderation

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.android.feed.FeedError
import pl.hejtownik.android.feed.FeedLoadState
import pl.hejtownik.android.feed.toFeedError
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.model.Report
import pl.hejtownik.core.model.ReportGroup
import pl.hejtownik.core.model.ReportSource
import pl.hejtownik.core.model.ReportStatus
import pl.hejtownik.core.model.groupedByContent
import pl.hejtownik.core.repo.ModerationRepository
import pl.hejtownik.core.repo.ReportFilter
import pl.hejtownik.core.repo.ReportOrder

enum class ReportsTab { Pending, Automoderator, Decided }

@Immutable
data class ReportsState(
    val tab: ReportsTab = ReportsTab.Pending,
    val groups: List<ReportGroup> = emptyList(),
    val loadState: FeedLoadState = FeedLoadState.Initial,
    val refreshing: Boolean = false,
    val appending: Boolean = false,
    val appendError: FeedError? = null,
    val hasMore: Boolean = false,
    val unavailable: Boolean = false,
)

class ReportsViewModel(
    private val moderation: ModerationRepository,
    private val viewer: ViewerStore,
) : ViewModel() {

    private val _state = MutableStateFlow(ReportsState())
    val state: StateFlow<ReportsState> = _state.asStateFlow()

    private var reports: List<Report> = emptyList()
    private var nextPage = 1
    private var generation = 0
    private var job: Job? = null

    init {
        load(refresh = false)
    }

    fun selectTab(tab: ReportsTab) {
        if (tab == _state.value.tab) return
        reports = emptyList()
        _state.update { ReportsState(tab = tab) }
        load(refresh = false)
    }

    fun refresh() = load(refresh = true)

    fun retry() = load(refresh = false)

    private fun load(refresh: Boolean) {
        job?.cancel()
        val gen = ++generation
        nextPage = 1
        val keep = refresh && reports.isNotEmpty()
        if (!keep) reports = emptyList()
        _state.update {
            it.copy(
                refreshing = refresh,
                appending = false,
                appendError = null,
                unavailable = false,
                groups = if (keep) it.groups else emptyList(),
                loadState = if (keep) it.loadState else FeedLoadState.Initial,
            )
        }
        job = viewModelScope.launch {
            val tab = _state.value.tab
            when (val result = fetch(tab, 1)) {
                is Fetched.Failed -> if (gen == generation) fail(result.error)
                is Fetched.Ok -> if (gen == generation) {
                    reports = result.reports.distinctBy { it.uuid }
                    nextPage = 2
                    publish(hasMore = result.hasMore)
                }
            }
        }
    }

    fun loadMore() {
        val s = _state.value
        if (s.appending || !s.hasMore || s.loadState != FeedLoadState.Content) return
        val gen = generation
        _state.update { it.copy(appending = true, appendError = null) }
        job = viewModelScope.launch {
            when (val result = fetch(s.tab, nextPage)) {
                is Fetched.Failed -> if (gen == generation) {
                    if (result.error == ApiError.Forbidden) viewer.revokeModerator()
                    _state.update { it.copy(appending = false, appendError = result.error.toFeedError()) }
                }
                is Fetched.Ok -> if (gen == generation) {
                    val known = reports.mapTo(HashSet()) { it.uuid }
                    reports = reports + result.reports.filter { known.add(it.uuid) }
                    nextPage += 1
                    publish(hasMore = result.hasMore)
                }
            }
        }
    }

    private fun publish(hasMore: Boolean) {
        val groups = reports.groupedByContent()
        _state.update {
            it.copy(
                groups = groups,
                loadState = if (groups.isEmpty()) FeedLoadState.Empty else FeedLoadState.Content,
                refreshing = false,
                appending = false,
                appendError = null,
                hasMore = hasMore,
            )
        }
    }

    private fun fail(error: ApiError) {

        if (error == ApiError.Forbidden) viewer.revokeModerator()
        val unavailable = error == ApiError.Forbidden || error == ApiError.Unauthorized
        _state.update {
            it.copy(
                refreshing = false,
                unavailable = unavailable,
                loadState = if (reports.isNotEmpty() && !unavailable) it.loadState else FeedLoadState.Error(error.toFeedError()),
            )
        }
    }

    private sealed interface Fetched {
        data class Ok(val reports: List<Report>, val hasMore: Boolean) : Fetched
        data class Failed(val error: ApiError) : Fetched
    }

    private suspend fun fetch(tab: ReportsTab, page: Int): Fetched = when (tab) {
        ReportsTab.Pending -> single(ReportFilter(status = ReportStatus.Pending, orderBy = ReportOrder.CreatedAt), page)
        ReportsTab.Automoderator -> single(
            ReportFilter(status = ReportStatus.Pending, source = ReportSource.Automoderator, orderBy = ReportOrder.CreatedAt),
            page,
        )
        ReportsTab.Decided -> coroutineScope {
            val resolved = async { moderation.reports(ReportFilter(status = ReportStatus.Resolved, orderBy = ReportOrder.DecidedAt), page) }
            val rejected = async { moderation.reports(ReportFilter(status = ReportStatus.Rejected, orderBy = ReportOrder.DecidedAt), page) }
            val a = resolved.await()
            val b = rejected.await()
            val error = (a as? ApiResult.Err)?.error ?: (b as? ApiResult.Err)?.error
            if (error != null) {
                Fetched.Failed(error)
            } else {
                val pa = (a as ApiResult.Ok).value
                val pb = (b as ApiResult.Ok).value
                val merged = (pa.items + pb.items).sortedByDescending { it.decidedAt }
                Fetched.Ok(merged, hasMore = pa.hasNext || pb.hasNext)
            }
        }
    }

    private suspend fun single(filter: ReportFilter, page: Int): Fetched = when (val result: ApiResult<Page<Report>> = moderation.reports(filter, page)) {
        is ApiResult.Err -> Fetched.Failed(result.error)
        is ApiResult.Ok -> Fetched.Ok(result.value.items, result.value.hasNext)
    }
}
