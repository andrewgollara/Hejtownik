package pl.hejtownik.android.feed

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.model.Tag
import pl.hejtownik.core.repo.TagRepository

data class TagPickerState(
    val query: String = "",
    val suggestions: List<String> = emptyList(),
    val loading: Boolean = true,
    val appending: Boolean = false,
    val endReached: Boolean = false,
    val error: FeedError? = null,
)

class TagPickerViewModel(private val tags: TagRepository) : ViewModel() {

    private val _state = MutableStateFlow(TagPickerState())
    val state: StateFlow<TagPickerState> = _state.asStateFlow()

    private var generation = 0
    private var nextPage = 1
    private var job: Job? = null

    init {
        search(debounce = false)
    }

    fun setQuery(text: String) {
        if (text == _state.value.query) return
        _state.update { it.copy(query = text) }
        search(debounce = text.isNotBlank())
    }

    fun loadMore() {
        val current = _state.value
        if (current.loading || current.appending || current.endReached || current.error != null || current.suggestions.isEmpty()) return
        val requestGeneration = generation
        val page = nextPage
        val query = apiQuery()
        _state.update { it.copy(appending = true) }
        job = viewModelScope.launch {
            when (val result = tags.tags(query, page)) {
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
        if (current.suggestions.isEmpty()) {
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
            when (val result = tags.tags(apiQuery(), page = 1)) {
                is ApiResult.Ok -> if (requestGeneration == generation) showFirstPage(result.value)
                is ApiResult.Err -> if (requestGeneration == generation) {
                    _state.update { it.copy(loading = false, error = result.error.toFeedError()) }
                }
            }
        }
    }

    private fun showFirstPage(page: Page<Tag>) {
        nextPage = 2
        _state.update {
            it.copy(
                suggestions = page.items.map(Tag::name).distinct(),
                loading = false,
                endReached = page.items.isEmpty() || !page.hasNext,
            )
        }
    }

    private fun showNextPage(page: Page<Tag>, pageNumber: Int) {
        nextPage = pageNumber + 1
        _state.update { current ->
            val known = current.suggestions.toHashSet()
            current.copy(
                suggestions = current.suggestions + page.items.map(Tag::name).filter { known.add(it) },
                appending = false,
                endReached = page.items.isEmpty() || !page.hasNext,
            )
        }
    }

    private fun apiQuery(): String? = stripLeadingHashes(_state.value.query).ifEmpty { null }

    companion object {

        const val DEBOUNCE_MILLIS = 300L
    }
}
