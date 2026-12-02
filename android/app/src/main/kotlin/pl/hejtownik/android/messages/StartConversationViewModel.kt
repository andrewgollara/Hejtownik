package pl.hejtownik.android.messages

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.hejtownik.android.nav.cleanUsernameOrNull
import pl.hejtownik.android.nav.isPlainConversationId
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.model.Conversation
import pl.hejtownik.core.model.MessagingAccess
import pl.hejtownik.core.model.counterpart
import pl.hejtownik.core.repo.ConversationListStatus
import pl.hejtownik.core.repo.ConversationRepository
import pl.hejtownik.core.repo.MessagingOperation
import pl.hejtownik.core.repo.MessagingProblem
import pl.hejtownik.core.repo.toMessagingProblem
import kotlin.time.Clock

sealed interface StartPhase {

    data object Working : StartPhase

    data object NeedsTap : StartPhase

    data class Opened(val uuid: String) : StartPhase

    data object NeedsLogin : StartPhase

    data object NoAccess : StartPhase

    data object Self : StartPhase

    data class Failed(val problem: MessagingProblem) : StartPhase
}

class ConversationStarter(
    private val conversations: ConversationRepository,
    private val sessionManager: SessionManager,
    private val viewer: ViewerStore,
    private val accessStore: MessagingAccessStore,
    private val clock: Clock = Clock.System,
) {
    suspend fun open(username: String): StartPhase {
        val login = (sessionManager.state.value as? SessionState.LoggedIn)?.username ?: return StartPhase.NeedsLogin
        val name = cleanUsernameOrNull(username) ?: return StartPhase.Failed(MessagingProblem.Invalid(""))
        val me = viewer.username.value ?: login
        if (name.equals(me, ignoreCase = true) || name.equals(login, ignoreCase = true)) return StartPhase.Self
        accessStore.bind(login)
        if (accessStore.access.value != MessagingAccess.Verified) {
            if (!accessStore.mayProbe()) return StartPhase.NoAccess
            when (val probe = conversations.checkAccess()) {
                is ApiResult.Err -> return StartPhase.Failed(probe.error.toMessagingProblem(MessagingOperation.CheckAccess))
                is ApiResult.Ok -> {
                    accessStore.set(login, probe.value)
                    if (probe.value != MessagingAccess.Verified) return StartPhase.NoAccess
                }
            }
        }

        for (status in listOf(ConversationListStatus.Active, ConversationListStatus.Archived)) {
            when (val found = conversations.list(status, query = name, offset = 0, pageSize = 50)) {
                is ApiResult.Err -> return StartPhase.Failed(found.error.toMessagingProblem(MessagingOperation.List))
                is ApiResult.Ok -> found.value.items.firstOrNull { it.isWith(name, me) }?.let { return opened(it.uuid) }
            }
        }
        when (val first = conversations.list(ConversationListStatus.Active, query = null, offset = 0, pageSize = 50)) {
            is ApiResult.Err -> return StartPhase.Failed(first.error.toMessagingProblem(MessagingOperation.List))
            is ApiResult.Ok -> first.value.items.firstOrNull { it.isWith(name, me) }?.let { return opened(it.uuid) }
        }
        return when (val started = conversations.start(name)) {
            is ApiResult.Ok -> opened(started.value)
            is ApiResult.Err -> StartPhase.Failed(started.error.toMessagingProblem(MessagingOperation.Start))
        }
    }

    private fun Conversation.isWith(name: String, me: String): Boolean =
        participants.size == 2 && counterpart(me)?.username.equals(name, ignoreCase = true)

    private fun opened(uuid: String): StartPhase =
        if (isPlainConversationId(uuid)) StartPhase.Opened(uuid) else StartPhase.Failed(MessagingProblem.Unavailable)
}

data class StartUiState(val username: String, val phase: StartPhase = StartPhase.Working)

class StartRequests {
    private val asked = HashSet<String>()

    @Synchronized
    fun request(username: String) {
        asked += username.lowercase()
    }

    @Synchronized
    fun consume(username: String): Boolean = asked.remove(username.lowercase())
}

class StartConversationViewModel(
    username: String,
    private val starter: ConversationStarter,
    requests: StartRequests,
) : ViewModel() {

    private val _state = MutableStateFlow(StartUiState(username, if (requests.consume(username)) StartPhase.Working else StartPhase.NeedsTap))
    val state: StateFlow<StartUiState> = _state.asStateFlow()

    private var job: Job? = null

    init {
        if (_state.value.phase == StartPhase.Working) run()
    }

    fun retry() {
        if (job?.isActive == true) return
        run()
    }

    private fun run() {
        _state.update { it.copy(phase = StartPhase.Working) }
        job = viewModelScope.launch {
            val phase = starter.open(_state.value.username)
            _state.update { it.copy(phase = phase) }
        }
    }
}
