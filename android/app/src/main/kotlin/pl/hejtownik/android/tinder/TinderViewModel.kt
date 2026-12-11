package pl.hejtownik.android.tinder

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.android.feed.toFeedError
import pl.hejtownik.android.messages.MessageMapper
import pl.hejtownik.android.messages.MessageStrings
import pl.hejtownik.android.messages.MessageText
import pl.hejtownik.android.messages.MessagingAccessStore
import pl.hejtownik.android.settings.LocalSettings
import pl.hejtownik.android.settings.LocalSettingsStore
import pl.hejtownik.android.settings.MemoryLocalSettings
import pl.hejtownik.android.useractions.BlockedUsersStore
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.model.Conversation
import pl.hejtownik.core.model.ConversationStatus
import pl.hejtownik.core.model.MessagingAccess
import pl.hejtownik.core.model.counterpart
import pl.hejtownik.core.repo.ConversationListStatus
import pl.hejtownik.core.repo.ConversationRepository
import java.time.ZoneId
import kotlin.time.Clock

class TinderViewModel(
    private val conversations: ConversationRepository,
    private val sessionManager: SessionManager,
    private val viewer: ViewerStore,
    private val accessStore: MessagingAccessStore,
    private val blocked: BlockedUsersStore,
    private val store: TinderStore,
    private val strings: MessageStrings,
    private val clock: Clock = Clock.System,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
    private val settings: LocalSettingsStore = MemoryLocalSettings(LocalSettings(hejtoTinder = true)),
) : ViewModel() {

    private var account: String? = (sessionManager.state.value as? SessionState.LoggedIn)?.username

    private val _state = MutableStateFlow(TinderUiState(load = if (account == null) TinderLoad.NotSignedIn else TinderLoad.Loading))
    val state: StateFlow<TinderUiState> = _state.asStateFlow()

    private var read: List<Conversation> = emptyList()
    private var people: List<TinderCard> = emptyList()
    private var wiped = false

    private var front: String? = null
    private var loadJob: Job? = null

    init {
        if (account != null) {
            store.update { it.forAccount(account) }
            load()
        }
        viewModelScope.launch { store.state.collect { publish() } }

        viewModelScope.launch {
            blocked.names.collect {
                if (read.isNotEmpty()) {
                    people = cardsOf(read)
                    publish()
                }
            }
        }
        viewModelScope.launch {
            settings.settings.map { it.hejtoTinder }.distinctUntilChanged().collect { on ->
                if (!on) {
                    wipe()
                } else if (wiped) {
                    wiped = false
                    load()
                }
            }
        }
        viewModelScope.launch {
            sessionManager.state.map { (it as? SessionState.LoggedIn)?.username }.distinctUntilChanged().drop(1).collect { user ->
                if (!user.equals(account, ignoreCase = true)) {
                    account = user
                    read = emptyList()
                    people = emptyList()
                    front = null
                    store.update { it.forAccount(user) }
                    load()
                }
            }
        }
    }

    fun load() {
        loadJob?.cancel()
        when {
            account == null -> _state.update { it.copy(load = TinderLoad.NotSignedIn, deck = emptyList()) }
            accessStore.access.value != MessagingAccess.Verified -> _state.update { it.copy(load = TinderLoad.NeedsMessages, deck = emptyList()) }
            else -> {
                _state.update { it.copy(load = TinderLoad.Loading) }
                val asked = account
                loadJob = viewModelScope.launch {
                    val fetched = mutableListOf<Conversation>()
                    var offset: Int? = 0
                    var pages = 0
                    while (offset != null && pages < MAX_PAGES) {
                        when (val result = conversations.list(ConversationListStatus.Active, null, offset, PAGE_SIZE)) {
                            is ApiResult.Ok -> {
                                fetched += result.value.items
                                offset = result.value.nextOffset
                                pages++
                            }
                            is ApiResult.Err -> {
                                if (asked.equals(account, ignoreCase = true)) _state.update { it.copy(load = TinderLoad.Failed(result.error.toFeedError())) }
                                return@launch
                            }
                        }
                    }
                    if (!asked.equals(account, ignoreCase = true)) return@launch
                    read = fetched
                    people = cardsOf(fetched)
                    _state.update { it.copy(load = TinderLoad.Ready) }
                    publish()
                }
            }
        }
    }

    fun reloadIfWaiting() {
        if (_state.value.load == TinderLoad.NeedsMessages) load()
    }

    private fun wipe() {
        wiped = true
        loadJob?.cancel()
        read = emptyList()
        people = emptyList()
        front = null
        _state.value = TinderUiState()
    }

    fun match() = swipe(SwipeDecision.Match)

    fun pass() = swipe(SwipeDecision.Pass)

    private fun swipe(decision: SwipeDecision) {
        val card = _state.value.current ?: return
        front = null
        store.update { it.forAccount(account).withSwipe(card.username, decision) }
        publish()
        _state.update { it.copy(justMatched = card.takeIf { decision == SwipeDecision.Match }) }
    }

    fun undo() {
        val last = undoable() ?: return
        store.update { it.withoutLastSwipe() }
        front = last.username
        publish()
        _state.update { it.copy(justMatched = null) }
    }

    fun dismissMatch() = _state.update { it.copy(justMatched = null) }

    fun showRejectedAgain() {
        store.update { it.withoutPasses() }
        publish()
    }

    fun forgetMatch(username: String) {
        store.update { it.withoutSwipe(username) }
        publish()
    }

    fun forgetEverything() {
        front = null
        store.update { TinderState(account = account) }
        publish()
        _state.update { it.copy(justMatched = null) }
    }

    private fun undoable(): Swipe? = store.state.value.lastSwipe?.takeIf { last -> people.any { it.username.equals(last.username, ignoreCase = true) } }

    private fun me(): String = viewer.username.value ?: account.orEmpty()

    private fun cardsOf(conversationsRead: List<Conversation>): List<TinderCard> {
        val me = me()
        val mapper = MessageMapper(me, clock.now(), zone(), strings)
        return conversationsRead.mapNotNull { conversation ->
            if (conversation.status == ConversationStatus.Blocked || conversation.status == ConversationStatus.Left) return@mapNotNull null
            val other = conversation.counterpart(me) ?: return@mapNotNull null
            val row = mapper.row(conversation)
            val username = row.counterpart ?: return@mapNotNull null
            if (blocked.isBlocked(username)) return@mapNotNull null
            TinderCard(
                username = username,
                name = row.name,
                rank = other.rank?.let { MessageText.inline(it, RANK_MAX_CHARS) }?.takeIf { it.isNotEmpty() },
                avatarUrl = row.avatarUrl,
                snippet = row.preview,
            )
        }
    }

    private fun publish() {
        val kept = store.state.value
        val ready = _state.value.load == TinderLoad.Ready
        val deck = if (ready) TinderDeck.remaining(people, kept, front) else emptyList()
        val matches = kept.matches.asReversed().map { name -> TinderMatch(name, people.firstOrNull { it.username.equals(name, ignoreCase = true) }?.avatarUrl) }
        _state.update { it.copy(deck = deck, matches = matches, canUndo = undoable() != null, hasPasses = kept.passes.isNotEmpty()) }
    }

    companion object {
        const val PAGE_SIZE = 50
        const val MAX_PAGES = 6
        private const val RANK_MAX_CHARS = 40
    }
}
