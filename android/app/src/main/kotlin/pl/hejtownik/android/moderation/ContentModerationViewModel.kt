package pl.hejtownik.android.moderation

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
import pl.hejtownik.core.moderation.ActionLogSink
import pl.hejtownik.core.moderation.ContentAction
import pl.hejtownik.core.moderation.DecisionTarget
import pl.hejtownik.core.moderation.DeleteReason
import pl.hejtownik.core.moderation.ModerationFlow
import pl.hejtownik.core.moderation.ModerationFlowState
import pl.hejtownik.core.moderation.ModerationOp
import pl.hejtownik.core.moderation.ModerationWrites
import pl.hejtownik.core.moderation.UnavailableModerationWrites
import pl.hejtownik.core.moderation.WARNING_MAX
import pl.hejtownik.core.moderation.WARNING_MIN
import pl.hejtownik.core.moderation.MODERATOR_NOTE_MAX
import pl.hejtownik.core.moderation.allowedContentActions

data class ModerationTarget(
    val kind: DecisionTarget,
    val id: String,
    val postSlug: String,
    val username: String,
    val isDeleted: Boolean,
) {
    override fun toString(): String = "ModerationTarget(kind=$kind, deleted=$isDeleted)"
}

sealed interface ContentModerationStep {
    data class Menu(val target: ModerationTarget, val actions: List<ContentModerationChoice>) : ContentModerationStep {
        override fun toString(): String = "Menu(${actions.size} actions)"
    }

    data class Input(
        val target: ModerationTarget,
        val choice: ContentModerationChoice,
        val reason: DeleteReason? = null,
        val text: String = "",
        val invalid: Boolean = false,
    ) : ContentModerationStep {
        override fun toString(): String = "Input($choice)"
    }
}

enum class ContentModerationChoice(val action: ContentAction) {
    Delete(ContentAction.Delete),
    Restore(ContentAction.RestorePost),
    MarkNsfw(ContentAction.SetNsfw),
    UnmarkNsfw(ContentAction.SetNsfw),
    ChangeCommunity(ContentAction.ChangeCommunity),
    Note(ContentAction.ModeratorNote),
    Warn(ContentAction.WarnAuthor),
}

class ContentModerationViewModel(
    private val viewer: ViewerStore,
    writes: ModerationWrites = UnavailableModerationWrites,
    private val writesEnabled: Boolean = ModerationFeatures.writesEnabled,
    log: ActionLogSink = ActionLogSink.None,
    private val messages: SnackbarController = SnackbarController(),
) : ViewModel() {
    private val flow = ModerationFlow(viewModelScope, writes, { viewer.moderatorLevel.value }, writesEnabled, log)
    val flowState: StateFlow<ModerationFlowState> = flow.state

    private val _step = MutableStateFlow<ContentModerationStep?>(null)
    val step: StateFlow<ContentModerationStep?> = _step.asStateFlow()

    val moderatorLevel: StateFlow<pl.hejtownik.core.model.ModeratorLevel> get() = viewer.moderatorLevel

    init {
        viewModelScope.launch { viewer.moderatorLevel.collect { onLevelChanged() } }
    }

    private fun onLevelChanged() {
        val level = viewer.moderatorLevel.value
        val said = when (val step = _step.value) {
            null -> false
            is ContentModerationStep.Menu -> {
                val left = step.actions.filter { it in menuFor(step.target) }
                if (left.isNotEmpty()) {
                    if (left != step.actions) _step.value = step.copy(actions = left)
                    false
                } else {
                    _step.value = null
                    level.isModerator
                }
            }
            is ContentModerationStep.Input -> if (step.choice in menuFor(step.target)) false else {
                _step.value = null
                level.isModerator
            }
        }
        val confirming = flow.state.value as? ModerationFlowState.Confirming
        val cancelled = confirming != null && !level.hasAtLeast(confirming.op.minLevel)
        if (cancelled) {
            flow.cancel()
            _step.value = null
        }
        if (said || (cancelled && level.isModerator)) messages.show(SnackbarMessage(SnackbarText.ActionNoLongerAvailable))
    }

    fun offered(target: ModerationTarget): Boolean = menuFor(target).isNotEmpty()

    private fun menuFor(target: ModerationTarget): List<ContentModerationChoice> {
        if (!writesEnabled) return emptyList()
        val allowed = allowedContentActions(target.kind, viewer.moderatorLevel.value, target.isDeleted)
        return ContentModerationChoice.entries.filter { it.action in allowed && (it != ContentModerationChoice.Warn || target.username.isNotBlank()) }
    }

    fun open(target: ModerationTarget) {
        val menu = menuFor(target)
        if (menu.isNotEmpty() && flow.state.value == ModerationFlowState.Idle) _step.value = ContentModerationStep.Menu(target, menu)
    }

    fun close() {
        _step.value = null
    }

    fun choose(choice: ContentModerationChoice) {
        val menu = _step.value as? ContentModerationStep.Menu ?: return
        if (choice !in menu.actions) return
        when (choice) {
            ContentModerationChoice.Restore -> request(ModerationOp.Restore(menu.target.id))
            ContentModerationChoice.MarkNsfw -> request(ModerationOp.Flags(menu.target.id, nsfw = true, community = null, moderatorNote = null))
            ContentModerationChoice.UnmarkNsfw -> request(ModerationOp.Flags(menu.target.id, nsfw = false, community = null, moderatorNote = null))
            else -> _step.value = ContentModerationStep.Input(menu.target, choice)
        }
    }

    fun edit(reason: DeleteReason? = null, text: String? = null) {
        val input = _step.value as? ContentModerationStep.Input ?: return
        _step.value = input.copy(reason = reason ?: input.reason, text = text ?: input.text, invalid = false)
    }

    fun submitInput() {
        val input = _step.value as? ContentModerationStep.Input ?: return
        val text = input.text.trim()
        val target = input.target
        val op = when (input.choice) {
            ContentModerationChoice.Delete -> input.reason?.let {
                ModerationOp.Delete(target.kind, target.id, target.postSlug.takeIf { target.kind == DecisionTarget.Comment }, target.username, it, text.ifEmpty { null })
            }
            ContentModerationChoice.ChangeCommunity -> text.takeIf { it.isNotEmpty() }?.let { ModerationOp.Flags(target.id, null, it, null) }
            ContentModerationChoice.Note -> text.takeIf { it.length <= MODERATOR_NOTE_MAX }?.let { ModerationOp.Flags(target.id, null, null, it) }
            ContentModerationChoice.Warn -> text.takeIf { it.length in WARNING_MIN..WARNING_MAX }?.let { ModerationOp.Warn(target.username, it) }
            else -> null
        }
        if (op == null) {
            _step.update { (it as? ContentModerationStep.Input)?.copy(invalid = true) }
            return
        }
        request(op)
    }

    private fun request(op: ModerationOp) {

        flow.request(op)
    }

    fun confirm() = flow.confirm()

    fun cancelConfirmation() = flow.cancel()

    fun acknowledge(): Boolean {
        val done = flow.state.value is ModerationFlowState.Done
        flow.acknowledge()
        if (done) close()
        return done
    }
}
