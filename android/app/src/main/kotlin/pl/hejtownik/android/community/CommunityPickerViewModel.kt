package pl.hejtownik.android.community

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.hejtownik.android.feed.FeedError
import pl.hejtownik.android.feed.toFeedError
import pl.hejtownik.android.settings.LocalSettingsStore
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.model.Community
import pl.hejtownik.core.repo.CommunityRepository

data class CommunityPickerState(
    val query: String = "",
    val pinned: List<CommunityPick> = emptyList(),
    val communities: List<CommunityPick> = emptyList(),
    val loading: Boolean = true,
    val appending: Boolean = false,
    val endReached: Boolean = false,
    val error: FeedError? = null,
)

class CommunityPickerViewModel(
    private val communities: CommunityRepository,
    private val localSettings: LocalSettingsStore,
    private val requiredType: String? = null,
) : ViewModel() {

    private val _state = MutableStateFlow(CommunityPickerState(pinned = pinned()))
    val state: StateFlow<CommunityPickerState> = _state.asStateFlow()

    private var generation = 0
    private var nextPage = 1
    private var job: Job? = null

    init {
        search(debounce = false)

        viewModelScope.launch {
            localSettings.settings.collect { _state.update { current -> current.copy(pinned = pinned()) } }
        }
    }

    private fun pinned(): List<CommunityPick> =
        localSettings.settings.value.pinnedCommunities().filter { requiredType == null || it.accepts(requiredType) }

    fun setQuery(text: String) {
        if (text == _state.value.query) return
        _state.update { it.copy(query = text) }
        search(debounce = text.isNotBlank())
    }

    fun loadMore() {
        val current = _state.value
        if (current.loading || current.appending || current.endReached || current.error != null || current.communities.isEmpty()) return
        val requestGeneration = generation
        val page = nextPage
        _state.update { it.copy(appending = true) }
        job = viewModelScope.launch {
            when (val result = communities.communities(query = apiQuery(), page = page)) {
                is ApiResult.Ok -> if (requestGeneration == generation) showNextPage(result.value, page)
                is ApiResult.Err -> if (requestGeneration == generation) {
                    _state.update { it.copy(appending = false, error = result.error.toFeedError()) }
                }
            }
        }
    }

    fun retry() {
        val current = _state.value
        if (current.error == null) return
        if (current.communities.isEmpty()) {
            search(debounce = false)
        } else {
            _state.update { it.copy(error = null) }
            loadMore()
        }
    }

    private fun search(debounce: Boolean) {
        job?.cancel()
        val requestGeneration = ++generation

        _state.update { it.copy(loading = true, appending = false, endReached = false, error = null) }
        job = viewModelScope.launch {
            if (debounce) delay(DEBOUNCE_MILLIS)
            when (val result = communities.communities(query = apiQuery(), page = 1)) {
                is ApiResult.Ok -> if (requestGeneration == generation) showFirstPage(result.value)
                is ApiResult.Err -> if (requestGeneration == generation) {

                    _state.update { it.copy(communities = emptyList(), loading = false, error = result.error.toFeedError()) }
                }
            }
        }
    }

    private fun showFirstPage(page: Page<Community>) {
        nextPage = 2
        _state.update {
            it.copy(
                communities = page.items.toPicks(),
                loading = false,
                endReached = page.items.isEmpty() || !page.hasNext,
            )
        }
    }

    private fun showNextPage(page: Page<Community>, pageNumber: Int) {
        nextPage = pageNumber + 1
        _state.update { current ->
            val known = current.communities.mapTo(HashSet()) { it.slug }
            current.copy(
                communities = current.communities + page.items.toPicks().filter { known.add(it.slug) },
                appending = false,
                endReached = page.items.isEmpty() || !page.hasNext,
            )
        }
    }

    private fun List<Community>.toPicks(): List<CommunityPick> =
        mapNotNull(CommunityPick::from).filter { requiredType == null || it.accepts(requiredType) }.distinctBy { it.slug }

    private fun apiQuery(): String? = _state.value.query.trim().ifEmpty { null }

    companion object {

        const val DEBOUNCE_MILLIS = 300L
    }
}
