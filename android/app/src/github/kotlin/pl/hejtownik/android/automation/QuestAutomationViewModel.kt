package pl.hejtownik.android.automation

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pl.hejtownik.core.automation.AutomationComments
import pl.hejtownik.core.automation.AutomationCounters
import pl.hejtownik.core.automation.AutomationState
import pl.hejtownik.core.automation.DryRunEntry
import pl.hejtownik.core.automation.StopRecord
import kotlin.time.Clock
import kotlin.time.Instant

@Immutable
data class QuestAutomationUi(
    val prefs: AutomationPrefs = AutomationPrefs(),
    val on: Boolean = false,
    val lockedUntil: Instant? = null,
    val lastStop: StopRecord? = null,
    val counters: AutomationCounters = AutomationCounters(0, 0),
    val askingConsent: Boolean = false,
    val dryLog: List<DryRunEntry> = emptyList(),
) {
    val locked: Boolean get() = lockedUntil != null
}

class QuestAutomationViewModel(
    private val prefs: AutomationPrefsStore,
    state: StateFlow<AutomationState>,
    private val controller: AutomationStopper,
    eliteUnlocked: StateFlow<Boolean>,
    private val clock: Clock = Clock.System,
) : ViewModel() {

    private val asking = MutableStateFlow(false)

    val ui: StateFlow<QuestAutomationUi> = combine(prefs.state, state, eliteUnlocked, asking) { p, s, unlocked, ask ->
        val now = clock.now()
        QuestAutomationUi(
            prefs = p,
            on = p.settings(unlocked).enabled,
            lockedUntil = s.stoppedUntil?.takeIf { it > now },
            lastStop = s.lastStop,
            counters = s.counters(now),
            askingConsent = ask,
            dryLog = s.dryLog,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), QuestAutomationUi(prefs = prefs.state.value))

    fun setEnabled(on: Boolean) {
        if (!on) {
            stop()
            return
        }
        if (ui.value.locked || prefs.state.value.enabled) return
        if (!prefs.state.value.consented) {
            asking.value = true
            return
        }
        prefs.update { it.copy(enabled = true) }
    }

    fun confirmConsent() {
        if (!asking.value) return
        asking.value = false
        if (ui.value.locked) return
        prefs.update { it.copy(consented = true, enabled = true) }
    }

    fun dismissConsent() {
        asking.value = false
    }

    fun stop() {
        viewModelScope.launch { controller.stopNow() }
    }

    fun setPiorun(on: Boolean) = prefs.update { it.copy(piorun = on) }

    fun setStart(on: Boolean) = prefs.update { it.copy(start = on) }

    fun setComment(on: Boolean) = prefs.update { it.copy(comment = on) }

    fun setDryRun(on: Boolean) = prefs.update { it.copy(dryRun = on) }

    fun setQuiet(on: Boolean) = prefs.update { it.copy(quiet = on) }

    fun saveComments(text: String) = prefs.update { it.copy(comments = AutomationComments.parse(text)) }
}
