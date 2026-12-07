package pl.hejtownik.android.useractions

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
import pl.hejtownik.android.interact.Relation
import pl.hejtownik.android.interact.RelationSubject
import pl.hejtownik.android.interact.SnackbarController
import pl.hejtownik.android.interact.SnackbarMessage
import pl.hejtownik.android.interact.SnackbarText
import pl.hejtownik.android.interact.WriteKind
import pl.hejtownik.android.interact.WriteOutcome
import pl.hejtownik.android.interact.toOutcome
import pl.hejtownik.android.profile.AVATAR_MIN_WIDTH
import pl.hejtownik.android.profile.hejtoImageOrNull
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.model.UserSummary
import pl.hejtownik.core.repo.UserRepository

data class BlockedUserUi(val username: String, val avatarUrl: String?, val busy: Boolean = false)

sealed interface BlockedListState {
    data object Loading : BlockedListState

    data object LoggedOut : BlockedListState
    data class Failed(val kind: FeedError) : BlockedListState

    data class Content(
        val users: List<BlockedUserUi>,
        val hasMore: Boolean = false,
        val loadingMore: Boolean = false,
        val moreFailed: Boolean = false,
    ) : BlockedListState
}

class BlockedUsersViewModel(
    private val users: UserRepository,
    private val sessionManager: SessionManager,
    private val blocked: BlockedUsersStore,
    private val messages: SnackbarController,
) : ViewModel() {

    private val _state = MutableStateFlow<BlockedListState>(BlockedListState.Loading)
    val state: StateFlow<BlockedListState> = _state.asStateFlow()

    private var page = 0
    private var loadJob: Job? = null

    init {
        load()
    }

    fun retry() = load()

    private fun load() {
        loadJob?.cancel()
        if (sessionManager.state.value !is SessionState.LoggedIn) {
            _state.value = BlockedListState.LoggedOut
            return
        }
        _state.value = BlockedListState.Loading
        val generation = blocked.generation
        loadJob = viewModelScope.launch {
            when (val result = users.blockedUsers(page = 1, pageSize = PAGE_SIZE)) {
                is ApiResult.Err -> _state.value = BlockedListState.Failed(result.error.toFeedError())
                is ApiResult.Ok -> {
                    val shown = result.value.items.map { it.toRow() }
                    page = 1
                    shown.forEach { blocked.setIfCurrent(generation, it.username, true) }
                    _state.value = BlockedListState.Content(users = shown, hasMore = result.value.hasNext && result.value.items.isNotEmpty())
                }
            }
        }
    }

    fun loadMore() {
        val current = _state.value as? BlockedListState.Content ?: return
        if (!current.hasMore || current.loadingMore) return
        _state.value = current.copy(loadingMore = true, moreFailed = false)
        val generation = blocked.generation
        loadJob = viewModelScope.launch {
            when (val result = users.blockedUsers(page = page + 1, pageSize = PAGE_SIZE)) {
                is ApiResult.Err -> _state.update { (it as? BlockedListState.Content)?.copy(loadingMore = false, moreFailed = true) ?: it }
                is ApiResult.Ok -> {
                    page += 1
                    val more = result.value.items.map { it.toRow() }
                    more.forEach { blocked.setIfCurrent(generation, it.username, true) }
                    _state.update { state ->
                        val content = state as? BlockedListState.Content ?: return@update state
                        val known = content.users.map { it.username.lowercase() }.toSet()
                        content.copy(
                            users = content.users + more.filter { it.username.lowercase() !in known },
                            hasMore = result.value.hasNext && result.value.items.isNotEmpty(),
                            loadingMore = false,
                        )
                    }
                }
            }
        }
    }

    fun unblock(username: String, onRequireLogin: () -> Unit) {
        val content = _state.value as? BlockedListState.Content ?: return
        val row = content.users.firstOrNull { it.username == username } ?: return
        if (row.busy) return
        setBusy(username, true)
        val generation = blocked.generation
        viewModelScope.launch {
            val result = users.unblock(username)
            when (val outcome = result.toOutcome(wantsOn = false)) {
                WriteOutcome.Done -> {
                    blocked.setIfCurrent(generation, username, false)
                    _state.update { state ->
                        (state as? BlockedListState.Content)?.copy(users = state.users.filter { it.username != username }) ?: state
                    }
                    messages.show(SnackbarMessage(SnackbarText.RelationChanged(RelationSubject.User, Relation.Block, added = false, name = username)))
                }
                WriteOutcome.LoginNeeded -> {
                    setBusy(username, false)
                    onRequireLogin()
                }
                is WriteOutcome.Failed -> {
                    setBusy(username, false)
                    messages.show(SnackbarMessage(SnackbarText.WriteFailed(WriteKind.UnblockUser, outcome.reason, username)))
                }
            }
        }
    }

    private fun setBusy(username: String, busy: Boolean) {
        _state.update { state ->
            (state as? BlockedListState.Content)?.copy(users = state.users.map { if (it.username == username) it.copy(busy = busy) else it }) ?: state
        }
    }

    private fun UserSummary.toRow() = BlockedUserUi(username = username, avatarUrl = avatar?.bestFor(AVATAR_MIN_WIDTH)?.hejtoImageOrNull())

    private companion object {

        const val PAGE_SIZE = 50
    }
}
