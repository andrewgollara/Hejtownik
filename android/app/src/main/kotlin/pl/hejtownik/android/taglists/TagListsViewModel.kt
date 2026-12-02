package pl.hejtownik.android.taglists

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.hejtownik.android.feed.FeedError
import pl.hejtownik.android.feed.toFeedError
import pl.hejtownik.android.interact.Relation
import pl.hejtownik.android.interact.RelationSubject
import pl.hejtownik.android.interact.SnackbarController
import pl.hejtownik.android.interact.SnackbarMessage
import pl.hejtownik.android.interact.SnackbarText
import pl.hejtownik.android.interact.WriteKind
import pl.hejtownik.android.interact.WriteOutcome
import pl.hejtownik.android.interact.toOutcome
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.model.Tag
import pl.hejtownik.core.repo.TagRepository

enum class TagListKind { Followed, Blocked }

data class TagRowUi(val name: String, val busy: Boolean = false)

sealed interface TagListState {
    data object Loading : TagListState

    data object LoggedOut : TagListState
    data class Failed(val kind: FeedError) : TagListState

    data class Content(
        val rows: List<TagRowUi>,
        val hasMore: Boolean = false,
        val loadingMore: Boolean = false,
        val moreFailed: Boolean = false,
    ) : TagListState
}

data class TagListsUiState(
    val kind: TagListKind = TagListKind.Followed,
    val followed: TagListState = TagListState.Loading,
    val blocked: TagListState = TagListState.Loading,
) {
    val current: TagListState get() = if (kind == TagListKind.Followed) followed else blocked
}

class TagListsViewModel(
    private val tags: TagRepository,
    private val sessionManager: SessionManager,
    private val messages: SnackbarController,
) : ViewModel() {

    private val _state = MutableStateFlow(TagListsUiState())
    val state: StateFlow<TagListsUiState> = _state.asStateFlow()

    private val started = HashSet<TagListKind>()
    private val nextPage = HashMap<TagListKind, Int>()

    init {
        ensureLoaded(TagListKind.Followed)
    }

    fun select(kind: TagListKind) {
        _state.update { it.copy(kind = kind) }
        ensureLoaded(kind)
    }

    fun retry() {
        val kind = _state.value.kind
        started -= kind
        ensureLoaded(kind)
    }

    private fun isLoggedIn() = sessionManager.state.value is SessionState.LoggedIn

    private fun ensureLoaded(kind: TagListKind) {
        if (!started.add(kind)) return
        if (!isLoggedIn()) {
            set(kind) { TagListState.LoggedOut }
            return
        }
        set(kind) { TagListState.Loading }
        viewModelScope.launch {
            when (val result = fetch(kind, 1)) {
                is ApiResult.Err -> set(kind) { TagListState.Failed(result.error.toFeedError()) }
                is ApiResult.Ok -> {
                    nextPage[kind] = 2
                    set(kind) { TagListState.Content(rows = result.value.items.map { TagRowUi(it.name) }.distinctBy { it.name.lowercase() }, hasMore = more(result.value)) }
                }
            }
        }
    }

    fun loadMore() {
        val kind = _state.value.kind
        val content = _state.value.listOf(kind) as? TagListState.Content ?: return
        if (!content.hasMore || content.loadingMore) return
        set(kind) { content.copy(loadingMore = true, moreFailed = false) }
        val page = nextPage[kind] ?: 2
        viewModelScope.launch {
            when (val result = fetch(kind, page)) {
                is ApiResult.Err -> update(kind) { it.copy(loadingMore = false, moreFailed = true) }
                is ApiResult.Ok -> {
                    nextPage[kind] = page + 1
                    update(kind) { now ->
                        val known = now.rows.map { it.name.lowercase() }.toSet()
                        now.copy(
                            rows = now.rows + result.value.items.map { TagRowUi(it.name) }.filter { it.name.lowercase() !in known },
                            hasMore = more(result.value),
                            loadingMore = false,
                        )
                    }
                }
            }
        }
    }

    fun remove(name: String, onRequireLogin: () -> Unit) {
        val kind = _state.value.kind
        val row = (_state.value.listOf(kind) as? TagListState.Content)?.rows?.firstOrNull { it.name == name } ?: return
        if (row.busy) return
        if (!isLoggedIn()) return onRequireLogin()
        setBusy(kind, name, true)
        viewModelScope.launch {
            val result = if (kind == TagListKind.Followed) tags.unfollow(name) else tags.unblock(name)
            when (val outcome = result.toOutcome(wantsOn = false)) {
                WriteOutcome.Done -> {
                    update(kind) { it.copy(rows = it.rows.filter { row -> row.name != name }) }
                    val relation = if (kind == TagListKind.Followed) Relation.Follow else Relation.Block
                    messages.show(SnackbarMessage(SnackbarText.RelationChanged(RelationSubject.Tag, relation, added = false, name = name)))
                }
                WriteOutcome.LoginNeeded -> {
                    setBusy(kind, name, false)
                    onRequireLogin()
                }
                is WriteOutcome.Failed -> {
                    setBusy(kind, name, false)
                    val what = if (kind == TagListKind.Followed) WriteKind.UnfollowTag else WriteKind.UnblockTag
                    messages.show(SnackbarMessage(SnackbarText.WriteFailed(what, outcome.reason, name)))
                }
            }
        }
    }

    private suspend fun fetch(kind: TagListKind, page: Int): ApiResult<Page<Tag>> =
        if (kind == TagListKind.Followed) tags.followedTags(page, PAGE_SIZE) else tags.blockedTags(page, PAGE_SIZE)

    private fun more(page: Page<Tag>) = page.hasNext && page.items.isNotEmpty()

    private fun set(kind: TagListKind, change: () -> TagListState) {
        val value = change()
        _state.update { if (kind == TagListKind.Followed) it.copy(followed = value) else it.copy(blocked = value) }
    }

    private fun update(kind: TagListKind, change: (TagListState.Content) -> TagListState.Content) {
        _state.update { state ->
            val content = state.listOf(kind) as? TagListState.Content ?: return@update state
            if (kind == TagListKind.Followed) state.copy(followed = change(content)) else state.copy(blocked = change(content))
        }
    }

    private fun setBusy(kind: TagListKind, name: String, busy: Boolean) =
        update(kind) { content -> content.copy(rows = content.rows.map { if (it.name == name) it.copy(busy = busy) else it }) }

    private fun TagListsUiState.listOf(kind: TagListKind) = if (kind == TagListKind.Followed) followed else blocked

    private companion object {

        const val PAGE_SIZE = 50
    }
}
