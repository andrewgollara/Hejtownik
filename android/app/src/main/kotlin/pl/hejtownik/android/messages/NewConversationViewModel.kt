package pl.hejtownik.android.messages

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.android.search.UserListState
import pl.hejtownik.android.search.UserSearchLoader
import pl.hejtownik.android.useractions.BlockedUsersStore
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.repo.UserRepository

data class NewConversationUiState(
    val loggedIn: Boolean = false,
    val input: String = "",
    val users: UserListState = UserListState(),
) {
    override fun toString(): String = "NewConversationUiState(loggedIn=$loggedIn, found=${users.items.size})"
}

class NewConversationViewModel(
    users: UserRepository,
    private val sessionManager: SessionManager,
    private val viewer: ViewerStore,
    blocked: BlockedUsersStore,
    private val debounceMillis: Long = DEBOUNCE_MILLIS,
) : ViewModel() {

    private val _state = MutableStateFlow(NewConversationUiState(loggedIn = sessionManager.state.value is SessionState.LoggedIn))
    val state: StateFlow<NewConversationUiState> = _state.asStateFlow()

    private var pendingAsk: Job? = null
    private var appliedQuery: String? = null

    private fun me(): String = viewer.username.value ?: (sessionManager.state.value as? SessionState.LoggedIn)?.username.orEmpty()

    private val loader = UserSearchLoader(
        scope = viewModelScope,
        users = users,
        holder = _state,
        read = { it.users },
        write = { state, list -> state.copy(users = list) },
        queryFor = { appliedQuery?.takeIf { _state.value.loggedIn } },
        pageSize = PAGE_SIZE,
        isBlocked = { name -> blocked.isBlocked(name) || name.equals(me(), ignoreCase = true) },
    )

    fun setInput(raw: String) {
        val text = raw.take(MAX_INPUT_CHARS)
        if (text == _state.value.input) return
        _state.update { it.copy(input = text) }
        pendingAsk?.cancel()
        val query = text.trim().takeIf { it.length >= MIN_QUERY_CHARS }
        if (query == appliedQuery) return
        if (query == null) {
            apply(null)
        } else {
            pendingAsk = viewModelScope.launch {
                delay(debounceMillis)
                apply(query)
            }
        }
    }

    private fun apply(query: String?) {
        appliedQuery = query
        if (query == null) loader.clear() else loader.loadFirstPage(refreshing = false)
    }

    fun loadNext() = loader.loadNext()

    fun retry() = loader.retry()

    fun refresh() = loader.refresh()

    companion object {
        const val DEBOUNCE_MILLIS = 400L
        const val MIN_QUERY_CHARS = 2
        const val MAX_INPUT_CHARS = 100
        const val PAGE_SIZE = 20
    }
}
