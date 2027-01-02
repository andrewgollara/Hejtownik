package pl.hejtownik.android.commandcenter.demo

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pl.hejtownik.android.commandcenter.CommandCenterNotice
import pl.hejtownik.android.commandcenter.CommandCenterScreenState
import pl.hejtownik.android.commandcenter.LiveWidgets
import pl.hejtownik.android.commandcenter.WatchActions
import pl.hejtownik.core.livewatch.LiveProfile
import pl.hejtownik.core.livewatch.RefreshResult
import pl.hejtownik.core.livewatch.demo.DemoPhase
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

@Immutable
data class CommandCenterDemoState(
    val panel: CommandCenterScreenState.Ready,
    val phase: DemoPhase,
    val fast: Boolean,
    val widgets: LiveWidgets = LiveWidgets.Empty,
)

class CommandCenterDemoViewModel(runs: DemoRuns) : ViewModel() {
    private val run: DemoRun = runs.start(LiveProfile.Zwykly)
    private val notice = MutableStateFlow<CommandCenterNotice?>(null)
    private val profile = MutableStateFlow(LiveProfile.Zwykly)
    private var noticeJob: Job? = null

    val clock: Clock get() = run.clock

    private val panel = combine(run.session.state, notice, profile) { state, note, chosen ->
        CommandCenterScreenState.Ready(state, note, chosen)
    }

    private val widgets = combine(run.session.feed.reports, run.session.feed.posts, run.session.feed.comments, run.session.feed.decisions, ::LiveWidgets)

    val state: StateFlow<CommandCenterDemoState> = combine(panel, run.phase, run.fast, widgets) { ready, phase, fast, lists ->
        CommandCenterDemoState(ready, phase, fast, lists)
    }.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        CommandCenterDemoState(
            CommandCenterScreenState.Ready(run.session.state.value, null, profile.value),
            run.phase.value,
            run.fast.value,
            LiveWidgets.of(run.session.feed),
        ),
    )

    init {
        run.session.start()
    }

    val watchActions: WatchActions get() = run.session.watchActions

    fun setScreenStarted(started: Boolean) = run.session.setScreenStarted(started)

    fun refresh() {
        if (run.session.refresh() == RefreshResult.TooSoon) showNotice()
    }

    fun togglePause() = run.session.togglePause()

    fun setProfile(value: LiveProfile) {
        profile.value = value
        run.setProfile(value)
    }

    fun touch() = run.session.touch()

    fun retrySession() = run.session.retrySession()

    fun setFast(on: Boolean) = run.setFast(on)

    private fun showNotice() {
        notice.value = CommandCenterNotice.JustRefreshed
        noticeJob?.cancel()
        noticeJob = viewModelScope.launch {
            delay(NOTICE_FOR)
            notice.value = null
        }
    }

    override fun onCleared() {
        run.close()
        super.onCleared()
    }

    private companion object {
        val NOTICE_FOR: Duration = 2.seconds
    }
}
