package pl.hejtownik.android.reactions

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.hejtownik.android.feed.FeedError
import pl.hejtownik.android.feed.toFeedError
import pl.hejtownik.android.nav.ReactionTarget
import pl.hejtownik.android.search.UserResultUi
import pl.hejtownik.android.search.toUserResult
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.repo.ReactionRepository

@Immutable
data class ReactionsUiState(
    val loading: Boolean = true,
    val users: List<UserResultUi> = emptyList(),

    val total: Int? = null,
    val error: FeedError? = null,
    val appending: Boolean = false,
    val appendError: FeedError? = null,
    val endReached: Boolean = false,
) {
    val empty: Boolean get() = !loading && error == null && users.isEmpty()
}

class ReactionsViewModel(
    private val target: ReactionTarget,
    private val reactions: ReactionRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(ReactionsUiState())
    val state: StateFlow<ReactionsUiState> = _state.asStateFlow()

    private var page = 0
    private var job: Job? = null

    init {
        loadFirst()
    }

    fun retry() {
        if (_state.value.error != null) loadFirst() else loadNext()
    }

    fun loadNext() {
        val now = _state.value
        if (job?.isActive == true || now.loading || now.error != null || now.endReached) return
        _state.update { it.copy(appending = true, appendError = null) }
        job = viewModelScope.launch {
            when (val result = fetch(page + 1)) {
                is ApiResult.Ok -> {
                    page += 1
                    val fresh = result.value.items.map { it.author.toUserResult() }
                    _state.update { cur ->
                        val known = cur.users.mapTo(HashSet()) { it.username }
                        cur.copy(
                            users = cur.users + fresh.filter { known.add(it.username) },
                            total = result.value.total,
                            appending = false,
                            endReached = fresh.isEmpty() || !result.value.hasNext,
                        )
                    }
                }
                is ApiResult.Err -> _state.update { it.copy(appending = false, appendError = result.error.toFeedError()) }
            }
        }
    }

    private fun loadFirst() {
        job?.cancel()
        page = 0
        _state.value = ReactionsUiState()
        job = viewModelScope.launch {
            when (val result = fetch(1)) {
                is ApiResult.Ok -> {
                    page = 1
                    val users = result.value.items.map { it.author.toUserResult() }.distinctBy { it.username }
                    _state.value = ReactionsUiState(
                        loading = false,
                        users = users,
                        total = result.value.total,
                        endReached = users.isEmpty() || !result.value.hasNext,
                    )
                }
                is ApiResult.Err -> _state.value = ReactionsUiState(loading = false, error = result.error.toFeedError())
            }
        }
    }

    private suspend fun fetch(page: Int) = when (target) {
        is ReactionTarget.Post -> reactions.postReactions(target.slug, page)
        is ReactionTarget.Comment -> reactions.commentReactions(target.slug, target.commentId, page)
    }
}
