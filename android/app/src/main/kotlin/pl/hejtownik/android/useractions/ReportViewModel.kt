package pl.hejtownik.android.useractions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import pl.hejtownik.android.interact.WriteOutcome
import pl.hejtownik.android.interact.toCreateOutcome
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.repo.REPORT_TEXT_MAX_LENGTH
import pl.hejtownik.core.repo.ReportReason
import pl.hejtownik.core.repo.ReportRepository
import pl.hejtownik.core.repo.ReportTarget

enum class ReportPhase { Choosing, Confirming, Sending, Sent }

data class ReportUiState(
    val target: ReportTarget,
    val phase: ReportPhase = ReportPhase.Choosing,
    val reason: ReportReason? = null,
    val details: String = "",
    val refusal: ActionRefusal? = null,
    val alreadySent: Boolean = false,
) {

    val canReview: Boolean
        get() = reason != null && (reason != ReportReason.Other || details.isNotBlank())

    override fun toString(): String =
        "ReportUiState(target=$target, phase=$phase, reason=$reason, detailsLength=${details.length}, refusal=$refusal, alreadySent=$alreadySent)"
}

class ReportViewModel(
    private val reports: ReportRepository,
    private val sessionManager: SessionManager,
) : ViewModel() {

    private val _state = MutableStateFlow<ReportUiState?>(null)
    val state: StateFlow<ReportUiState?> = _state.asStateFlow()

    private val sent = HashSet<String>()

    fun start(target: ReportTarget, onRequireLogin: () -> Unit) {

        if (_state.value?.phase == ReportPhase.Sending) return
        if (sessionManager.state.value !is SessionState.LoggedIn) {
            onRequireLogin()
            return
        }
        val already = keyOf(target) in sent
        _state.value = ReportUiState(target = target, phase = if (already) ReportPhase.Sent else ReportPhase.Choosing, alreadySent = already)
    }

    fun choose(reason: ReportReason) = edit(ReportPhase.Choosing) { it.copy(reason = reason, refusal = null) }

    fun setDetails(text: String) = edit(ReportPhase.Choosing) { it.copy(details = text.take(REPORT_TEXT_MAX_LENGTH), refusal = null) }

    fun review() = edit(ReportPhase.Choosing) { if (it.canReview) it.copy(phase = ReportPhase.Confirming, refusal = null) else it }

    fun backToChoice() = edit(ReportPhase.Confirming) { it.copy(phase = ReportPhase.Choosing, refusal = null) }

    fun dismiss() {
        if (_state.value?.phase == ReportPhase.Sending) return
        _state.value = null
    }

    fun submit(onRequireLogin: () -> Unit) {
        val current = _state.value ?: return
        if (current.phase != ReportPhase.Confirming) return
        val reason = current.reason ?: return
        _state.value = current.copy(phase = ReportPhase.Sending, refusal = null)
        viewModelScope.launch {
            val result = reports.report(current.target, reason, current.details.takeIf { reason == ReportReason.Other })
            when (val outcome = result.toCreateOutcome()) {
                WriteOutcome.Done -> {
                    sent += keyOf(current.target)
                    _state.value = _state.value?.copy(phase = ReportPhase.Sent, refusal = null)
                }
                WriteOutcome.LoginNeeded -> {
                    _state.value = _state.value?.copy(phase = ReportPhase.Confirming)
                    onRequireLogin()
                }
                is WriteOutcome.Failed -> {
                    val refusal = (result as? ApiResult.Err)?.toRefusal() ?: ActionRefusal(outcome.reason)
                    _state.value = _state.value?.copy(phase = ReportPhase.Confirming, refusal = refusal)
                }
            }
        }
    }

    private fun edit(phase: ReportPhase, change: (ReportUiState) -> ReportUiState) {
        val current = _state.value ?: return
        if (current.phase == phase) _state.value = change(current)
    }

    private fun keyOf(target: ReportTarget) = "${target.type}:${target.identifier}".lowercase()
}
