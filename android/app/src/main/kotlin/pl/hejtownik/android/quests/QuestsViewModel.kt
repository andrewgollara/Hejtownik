package pl.hejtownik.android.quests

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.hejtownik.android.feed.ContentPreferencesSource
import pl.hejtownik.android.quests.widget.QuestWidgetPublisher
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.model.UserQuest
import pl.hejtownik.core.repo.QuestOffer
import pl.hejtownik.core.repo.QuestPlan
import pl.hejtownik.core.repo.QuestProblem
import pl.hejtownik.core.repo.QuestRepository
import pl.hejtownik.core.repo.toQuestProblem
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

enum class QuestsLoad { Loading, Ready, Failed }

sealed interface QuestNotice {
    data object Started : QuestNotice

    data class StartFailed(val problem: QuestProblem) : QuestNotice

    data class RefreshFailed(val problem: QuestProblem) : QuestNotice
}

@Immutable
data class QuestsUiState(
    val now: Instant,
    val loggedIn: Boolean = false,
    val load: QuestsLoad = QuestsLoad.Loading,
    val quests: List<UserQuest> = emptyList(),
    val problem: QuestProblem? = null,
    val refreshing: Boolean = false,
    val questsOff: Boolean = false,
    val askingToStart: Boolean = false,
    val starting: Boolean = false,
    val notice: QuestNotice? = null,
) {
    val loginRequired: Boolean get() = !loggedIn || problem == QuestProblem.SignedOut

    val current: UserQuest? get() = QuestPlan.current(quests, now)

    val offer: QuestOffer get() = QuestPlan.offer(quests, now)

    val history: List<UserQuest> get() = current.let { running -> quests.filter { it !== running } }

    val canStart: Boolean get() = !loginRequired && !questsOff && load == QuestsLoad.Ready && !starting && offer == QuestOffer.Now
}

class QuestsViewModel(
    private val repository: QuestRepository,
    private val sessionManager: SessionManager,
    private val preferences: ContentPreferencesSource,
    private val clock: Clock = Clock.System,
    private val widget: QuestWidgetPublisher = QuestWidgetPublisher.None,
) : ViewModel() {

    private val _state = MutableStateFlow(
        QuestsUiState(
            now = clock.now(),
            loggedIn = sessionManager.state.value is SessionState.LoggedIn,
            questsOff = preferences.preferences.value.questsOff,
        ),
    )
    val state: StateFlow<QuestsUiState> = _state.asStateFlow()

    private var loadJob: Job? = null
    private var generation = 0
    private var lastReadAt: Instant? = null
    private var publishedOff: Boolean? = null

    private fun publish(items: List<UserQuest>, off: Boolean) {
        publishedOff = off
        widget.published(items, off)
    }

    init {
        if (_state.value.loggedIn) load(refreshing = false)
        viewModelScope.launch {
            var before = _state.value.loggedIn
            sessionManager.state.map { it is SessionState.LoggedIn }.distinctUntilChanged().collect { loggedIn ->
                if (loggedIn == before) return@collect
                before = loggedIn
                generation++
                loadJob?.cancel()
                if (loggedIn) {
                    _state.update { it.copy(loggedIn = true, load = QuestsLoad.Loading, problem = null, quests = emptyList(), notice = null) }
                    load(refreshing = false)
                } else {

                    _state.update { QuestsUiState(now = clock.now(), loggedIn = false, questsOff = it.questsOff) }
                }
            }
        }
        viewModelScope.launch {
            preferences.preferences.map { it.questsOff }.distinctUntilChanged().collect { off ->
                _state.update { it.copy(questsOff = off) }
                _state.value.let { if (it.loggedIn && it.load == QuestsLoad.Ready && publishedOff != off) publish(it.quests, off) }
            }
        }
    }

    fun tick() {
        _state.update { it.copy(now = clock.now()) }
    }

    fun refresh() {
        if (!_state.value.loggedIn) return
        load(refreshing = _state.value.load == QuestsLoad.Ready)
    }

    fun resume() {
        val state = _state.value
        if (!state.loggedIn || state.load != QuestsLoad.Ready || state.refreshing) return
        val last = lastReadAt
        if (last != null && clock.now() - last < RESUME_GAP_SECONDS.seconds) return
        load(refreshing = true)
    }

    private fun load(refreshing: Boolean) {
        if (loadJob?.isActive == true && !refreshing) return
        loadJob?.cancel()
        val mine = ++generation
        _state.update {
            if (refreshing) it.copy(refreshing = true) else it.copy(load = QuestsLoad.Loading, problem = null, refreshing = false)
        }
        loadJob = viewModelScope.launch {

            preferences.preferences.first { it.settled }
            val result = repository.list()
            if (mine != generation) return@launch
            lastReadAt = clock.now()
            when (result) {
                is ApiResult.Ok -> {
                    _state.update {
                        it.copy(now = clock.now(), load = QuestsLoad.Ready, quests = result.value.items, problem = null, refreshing = false)
                    }
                    publish(result.value.items, _state.value.questsOff)
                }
                is ApiResult.Err -> {
                    val problem = result.toQuestProblem()
                    _state.update {
                        if (it.load == QuestsLoad.Ready && problem != QuestProblem.SignedOut) {
                            it.copy(refreshing = false, notice = QuestNotice.RefreshFailed(problem))
                        } else {
                            it.copy(refreshing = false, load = QuestsLoad.Failed, problem = problem)
                        }
                    }
                }
            }
        }
    }

    fun askToStart() {
        _state.update { if (it.canStart) it.copy(askingToStart = true, notice = null) else it }
    }

    fun dismissStart() {
        _state.update { it.copy(askingToStart = false) }
    }

    fun dismissNotice() {
        _state.update { it.copy(notice = null) }
    }

    fun confirmStart() {
        val state = _state.value
        if (!state.askingToStart || state.starting) return
        if (!state.copy(askingToStart = false).canStart) {
            _state.update { it.copy(askingToStart = false) }
            return
        }
        _state.update { it.copy(askingToStart = false, starting = true, notice = null) }
        viewModelScope.launch {
            when (val result = repository.start()) {
                is ApiResult.Ok -> {
                    _state.update { it.copy(starting = false, notice = QuestNotice.Started) }
                    load(refreshing = true)
                }
                is ApiResult.Err -> {
                    _state.update { it.copy(starting = false, notice = QuestNotice.StartFailed(result.toQuestProblem())) }

                    load(refreshing = _state.value.load == QuestsLoad.Ready)
                }
            }
        }
    }

    companion object {
        const val RESUME_GAP_SECONDS = 15
    }
}
