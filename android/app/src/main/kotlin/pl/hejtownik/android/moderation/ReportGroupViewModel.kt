package pl.hejtownik.android.moderation

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.android.interact.SnackbarController
import pl.hejtownik.android.interact.SnackbarMessage
import pl.hejtownik.android.interact.SnackbarText
import pl.hejtownik.android.feed.FeedLoadState
import pl.hejtownik.android.feed.toFeedError
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.model.ModeratorLevel
import pl.hejtownik.core.model.ReportGroup
import pl.hejtownik.core.model.ReportStatus
import pl.hejtownik.core.moderation.ActionLogSink
import pl.hejtownik.core.moderation.DecisionProblem
import pl.hejtownik.core.moderation.DecisionTarget
import pl.hejtownik.core.moderation.ModerationFlow
import pl.hejtownik.core.moderation.ModerationFlowState
import pl.hejtownik.core.moderation.ModerationOp
import pl.hejtownik.core.moderation.ModerationWrites
import pl.hejtownik.core.moderation.ReportDecision
import pl.hejtownik.core.moderation.UnavailableModerationWrites
import pl.hejtownik.core.moderation.allowedActions
import pl.hejtownik.core.moderation.validateDecision
import pl.hejtownik.core.model.ReportedType
import pl.hejtownik.core.model.groupedByContent
import pl.hejtownik.core.repo.ModerationRepository
import pl.hejtownik.core.repo.ReportFilter
import pl.hejtownik.core.repo.ReportOrder

@Immutable
data class ReportGroupState(
    val group: ReportGroup? = null,
    val loadState: FeedLoadState = FeedLoadState.Initial,
    val unavailable: Boolean = false,
    val form: DecisionForm? = null,
    val problems: List<DecisionProblem> = emptyList(),
)

class ReportGroupViewModel(
    private val type: String,
    private val identifier: String,
    private val moderation: ModerationRepository,
    private val viewer: ViewerStore,
    writes: ModerationWrites = UnavailableModerationWrites,
    private val writesEnabled: Boolean = ModerationFeatures.writesEnabled,
    log: ActionLogSink = ActionLogSink.None,
    private val messages: SnackbarController = SnackbarController(),
) : ViewModel() {
    private val flow = ModerationFlow(viewModelScope, writes, { viewer.moderatorLevel.value }, writesEnabled, log)
    val flowState: StateFlow<ModerationFlowState> = flow.state

    private val _state = MutableStateFlow(ReportGroupState())
    val state: StateFlow<ReportGroupState> = _state.asStateFlow()

    init {
        load()
        viewModelScope.launch { viewer.moderatorLevel.collect { onLevelChanged() } }
    }

    private fun onLevelChanged() {
        val level = viewer.moderatorLevel.value
        var closed = false
        val confirming = flow.state.value as? ModerationFlowState.Confirming
        if (confirming != null && !level.hasAtLeast(confirming.op.minLevel)) {
            flow.cancel()
            closed = true
        }
        val form = _state.value.form
        if (form != null) {
            val target = _state.value.group?.let { decisionTargetOf(it.type) }
            val gone = !level.isModerator || target == null || validateDecision(form.toDraft(), target, level).any { it is DecisionProblem.NotAllowed }
            if (gone) closed = true
        }
        if (closed) {
            closeForm()
            if (level.isModerator) messages.show(SnackbarMessage(SnackbarText.ActionNoLongerAvailable))
        }
    }

    fun retry() {
        _state.update { ReportGroupState() }
        load()
    }

    fun canDecide(state: ReportGroupState): Boolean {
        val group = state.group ?: return false
        val target = decisionTargetOf(group.type) ?: return false
        return writesEnabled && viewer.moderatorLevel.value.isModerator && allowedActions(target, viewer.moderatorLevel.value).isNotEmpty() &&
            group.reports.any { it.reportStatus == ReportStatus.Pending }
    }

    fun openForm() {
        if (canDecide(_state.value)) _state.update { it.copy(form = DecisionForm(), problems = emptyList()) }
    }

    fun closeForm() {
        _state.update { it.copy(form = null, problems = emptyList()) }
    }

    fun editForm(change: (DecisionForm) -> DecisionForm) {
        _state.update { current -> current.form?.let { current.copy(form = change(it), problems = emptyList()) } ?: current }
    }

    fun submitForm() {
        val current = _state.value
        val form = current.form ?: return
        val group = current.group ?: return
        val target = decisionTargetOf(group.type) ?: return
        val level: ModeratorLevel = viewer.moderatorLevel.value
        val draft = form.toDraft()
        val problems = validateDecision(draft, target, level)
        if (problems.isNotEmpty()) {
            _state.update { it.copy(problems = problems) }
            return
        }
        val decision = ReportDecision.createOrNull(draft, target, level) ?: return
        val pending = group.reports.filter { it.reportStatus == ReportStatus.Pending }
        val uuid = pending.firstOrNull()?.uuid ?: return
        val username = group.content?.authorName ?: group.content?.username ?: group.identifier.orEmpty().takeIf { target == DecisionTarget.User }.orEmpty()
        flow.request(ModerationOp.Decide(uuid, decision, decision.effects(username, pending.size)))
    }

    fun confirm() = flow.confirm()

    fun cancelConfirmation() = flow.cancel()

    fun acknowledge() {
        val done = flow.state.value is ModerationFlowState.Done
        flow.acknowledge()
        if (done) {
            closeForm()
            retry()
        }
    }

    private fun load() {
        viewModelScope.launch {
            val filter = ReportFilter(type = ReportedType.fromWire(type), identifier = identifier, orderBy = ReportOrder.CreatedAt, limit = 50)
            when (val result = moderation.reports(filter, 1)) {
                is ApiResult.Err -> {
                    if (result.error == ApiError.Forbidden) viewer.revokeModerator()
                    val unavailable = result.error == ApiError.Forbidden || result.error == ApiError.Unauthorized
                    _state.update { it.copy(loadState = FeedLoadState.Error(result.error.toFeedError()), unavailable = unavailable) }
                }
                is ApiResult.Ok -> {
                    val group = result.value.items.groupedByContent().firstOrNull()
                    _state.update { it.copy(group = group, loadState = if (group == null) FeedLoadState.Empty else FeedLoadState.Content) }
                }
            }
        }
    }
}
