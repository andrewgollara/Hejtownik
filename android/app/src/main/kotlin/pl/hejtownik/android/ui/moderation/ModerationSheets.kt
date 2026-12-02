package pl.hejtownik.android.ui.moderation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import pl.hejtownik.android.R
import pl.hejtownik.android.moderation.ContentModerationChoice
import pl.hejtownik.android.moderation.ContentModerationStep
import pl.hejtownik.android.moderation.DecisionForm
import pl.hejtownik.android.moderation.ModerationEffectTexts
import pl.hejtownik.core.moderation.BanDuration
import pl.hejtownik.core.moderation.ContentFlag
import pl.hejtownik.core.moderation.DecisionProblem
import pl.hejtownik.core.moderation.DecisionTarget
import pl.hejtownik.core.moderation.DecisionType
import pl.hejtownik.core.moderation.DeleteReason
import pl.hejtownik.core.moderation.ModerationAction
import pl.hejtownik.core.moderation.ModerationFlowState
import pl.hejtownik.core.moderation.allowedActions
import pl.hejtownik.core.model.ModeratorLevel
import pl.hejtownik.designsystem.component.HejtoSheetDefaults
import pl.hejtownik.designsystem.theme.MinTouchTarget

@Composable
fun ModerationFlowHost(
    state: ModerationFlowState,
    texts: ModerationEffectTexts,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    onAcknowledge: () -> Unit,
) {
    when (state) {
        is ModerationFlowState.Confirming -> ModerationConfirmSheet(state = state, submitting = false, texts = texts, onConfirm = onConfirm, onCancel = onCancel)
        is ModerationFlowState.Submitting -> ModerationConfirmSheet(
            state = ModerationFlowState.Confirming(state.op, armed = true),
            submitting = true,
            texts = texts,
            onConfirm = {},
            onCancel = {},
        )
        ModerationFlowState.Done -> ResultDialog(stringResource(R.string.moderation_result_done), onAcknowledge)
        is ModerationFlowState.Failed -> ResultDialog(texts.failure(state.outcome), onAcknowledge)
        ModerationFlowState.Idle -> Unit
    }
}

@Composable
private fun ResultDialog(text: String, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.moderation_result_ok)) } },
        text = { Text(text) },
    )
}

private fun actionLabel(action: ModerationAction): Int = when (action) {
    ModerationAction.Deleted -> R.string.moderation_action_deleted
    ModerationAction.TagsFixed -> R.string.moderation_action_tags_fixed
    ModerationAction.Flagged -> R.string.moderation_action_flagged
    ModerationAction.CommunityChanged -> R.string.moderation_action_community_changed
    ModerationAction.ModeratorNote -> R.string.moderation_action_moderator_note
    ModerationAction.Warning -> R.string.moderation_action_warning
    ModerationAction.Ban -> R.string.moderation_action_ban
    ModerationAction.ProfileCleared -> R.string.moderation_action_profile_cleared
    ModerationAction.AccountLocked -> R.string.moderation_action_account_locked
    ModerationAction.AccountObserved -> R.string.moderation_action_account_observed
}

private fun problemLabel(problem: DecisionProblem): Int = when (problem) {
    is DecisionProblem.NotAllowed -> R.string.moderation_problem_not_allowed
    DecisionProblem.ResolvedNeedsAnAction -> R.string.moderation_problem_needs_action
    DecisionProblem.RejectionMayOnlyObserve -> R.string.moderation_problem_reject_observe
    DecisionProblem.DeleteNeedsReason -> R.string.moderation_problem_delete_reason
    DecisionProblem.DeleteExcludesPostEdits -> R.string.moderation_problem_delete_excludes
    DecisionProblem.TagCount, DecisionProblem.TagInvalid -> R.string.moderation_problem_tags
    DecisionProblem.FlagsMissing -> R.string.moderation_problem_flags
    DecisionProblem.CommunityMissing -> R.string.moderation_problem_community
    DecisionProblem.WarningLength -> R.string.moderation_problem_warning
    DecisionProblem.BanMissing, DecisionProblem.BanReasonLength, DecisionProblem.BanNoteLength -> R.string.moderation_problem_ban
    DecisionProblem.NoteLength -> R.string.moderation_problem_note
}

private fun banLabel(d: BanDuration): Int = when (d) {
    BanDuration.Hour1 -> R.string.moderation_ban_1h
    BanDuration.Hours12 -> R.string.moderation_ban_12h
    BanDuration.Hours24 -> R.string.moderation_ban_24h
    BanDuration.Days7 -> R.string.moderation_ban_7d
    BanDuration.Days30 -> R.string.moderation_ban_30d
}

private fun flagLabel(f: ContentFlag): Int = when (f) {
    ContentFlag.Nsfw -> R.string.moderation_flag_nsfw
    ContentFlag.Controversial -> R.string.moderation_flag_controversial
    ContentFlag.WarContent -> R.string.moderation_flag_war
}

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ReportDecisionSheet(
    form: DecisionForm,
    problems: List<DecisionProblem>,
    target: DecisionTarget,
    level: ModeratorLevel,
    onChange: ((DecisionForm) -> DecisionForm) -> Unit,
    onSubmit: () -> Unit,
    onClose: () -> Unit,
) {
    val allowed = allowedActions(target, level).let { set ->
        if (form.type == DecisionType.Rejected) set.filter { it == ModerationAction.AccountObserved } else set.toList()
    }
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = HejtoSheetDefaults.containerColor,
        tonalElevation = HejtoSheetDefaults.tonalElevation,
        scrimColor = HejtoSheetDefaults.scrimColor,
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(stringResource(R.string.moderation_decide_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = form.type == DecisionType.Resolved, onClick = { onChange { it.copy(type = DecisionType.Resolved) } }, label = { Text(stringResource(R.string.moderation_decide_resolved)) })
                FilterChip(selected = form.type == DecisionType.Rejected, onClick = { onChange { it.copy(type = DecisionType.Rejected) } }, label = { Text(stringResource(R.string.moderation_decide_rejected)) })
            }
            for (action in allowed) {
                Row(Modifier.fillMaxWidth().heightIn(min = MinTouchTarget), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = action in form.actions,
                        onCheckedChange = { on -> onChange { it.copy(actions = if (on) it.actions + action else it.actions - action) } },
                    )
                    Text(stringResource(actionLabel(action)), style = MaterialTheme.typography.bodyLarge)
                }
            }
            if (form.type == DecisionType.Resolved) {
                if (ModerationAction.Deleted in form.actions) {
                    Text(stringResource(R.string.moderation_field_reason), style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (reason in DeleteReason.entries) {
                            FilterChip(selected = form.deleteReason == reason, onClick = { onChange { it.copy(deleteReason = reason) } }, label = { Text(reason.text) })
                        }
                    }
                    Field(R.string.moderation_field_text_for_author, form.textForAuthor) { v -> onChange { it.copy(textForAuthor = v) } }
                }
                if (ModerationAction.TagsFixed in form.actions) Field(R.string.moderation_field_tags, form.tags, singleLine = true) { v -> onChange { it.copy(tags = v) } }
                if (ModerationAction.Flagged in form.actions) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (flag in ContentFlag.entries) {
                            FilterChip(
                                selected = flag in form.flags,
                                onClick = { onChange { it.copy(flags = if (flag in it.flags) it.flags - flag else it.flags + flag) } },
                                label = { Text(stringResource(flagLabel(flag))) },
                            )
                        }
                    }
                }
                if (ModerationAction.CommunityChanged in form.actions) Field(R.string.moderation_field_community, form.community, singleLine = true) { v -> onChange { it.copy(community = v) } }
                if (ModerationAction.ModeratorNote in form.actions) Field(R.string.moderation_field_note, form.moderatorNote) { v -> onChange { it.copy(moderatorNote = v) } }
                if (ModerationAction.Warning in form.actions) Field(R.string.moderation_field_warning, form.warning) { v -> onChange { it.copy(warning = v) } }
                if (ModerationAction.Ban in form.actions) {
                    Text(stringResource(R.string.moderation_field_ban_duration), style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (d in BanDuration.entries) {
                            FilterChip(selected = form.banDuration == d, onClick = { onChange { it.copy(banDuration = d) } }, label = { Text(stringResource(banLabel(d))) })
                        }
                    }
                    Field(R.string.moderation_field_ban_reason, form.banReason) { v -> onChange { it.copy(banReason = v) } }
                    Field(R.string.moderation_field_ban_note, form.banNote) { v -> onChange { it.copy(banNote = v) } }
                }
            }
            Field(R.string.moderation_field_comment, form.comment) { v -> onChange { it.copy(comment = v) } }
            Row(Modifier.fillMaxWidth().heightIn(min = MinTouchTarget), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text(stringResource(R.string.moderation_decide_apply_same), modifier = Modifier.weight(1f))
                Switch(checked = form.applyToSameResource, onCheckedChange = { on -> onChange { it.copy(applyToSameResource = on) } })
            }
            if (problems.isNotEmpty()) {
                val text = problems.map { stringResource(problemLabel(it)) }.distinct().joinToString("; ")
                Text(stringResource(R.string.moderation_problem_generic, text), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }
            Button(onClick = onSubmit, modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.moderation_decide_review)) }
            OutlinedButton(onClick = onClose, modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.moderation_decide_close)) }
        }
    }
}

@Composable
private fun Field(label: Int, value: String, singleLine: Boolean = false, onValue: (String) -> Unit) {
    OutlinedTextField(value = value, onValueChange = onValue, label = { Text(stringResource(label)) }, singleLine = singleLine, modifier = Modifier.fillMaxWidth())
}

private fun choiceLabel(choice: ContentModerationChoice, comment: Boolean): Int = when (choice) {
    ContentModerationChoice.Delete -> R.string.moderation_content_delete
    ContentModerationChoice.Restore -> R.string.moderation_content_restore
    ContentModerationChoice.MarkNsfw -> R.string.moderation_content_mark_nsfw
    ContentModerationChoice.UnmarkNsfw -> R.string.moderation_content_unmark_nsfw
    ContentModerationChoice.ChangeCommunity -> R.string.moderation_content_community
    ContentModerationChoice.Note -> R.string.moderation_content_note
    ContentModerationChoice.Warn -> R.string.moderation_content_warn
}

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ContentModerationSheet(
    step: ContentModerationStep,
    onChoose: (ContentModerationChoice) -> Unit,
    onEdit: (reason: DeleteReason?, text: String?) -> Unit,
    onSubmit: () -> Unit,
    onClose: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = HejtoSheetDefaults.containerColor,
        tonalElevation = HejtoSheetDefaults.tonalElevation,
        scrimColor = HejtoSheetDefaults.scrimColor,
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (step) {
                is ContentModerationStep.Menu -> {
                    val comment = step.target.kind == DecisionTarget.Comment
                    Text(
                        stringResource(if (comment) R.string.moderation_content_menu_comment else R.string.moderation_content_menu_post),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.semantics { heading() },
                    )
                    for (choice in step.actions) {
                        OutlinedButton(onClick = { onChoose(choice) }, modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTarget)) {
                            Text(stringResource(choiceLabel(choice, comment)))
                        }
                    }
                }
                is ContentModerationStep.Input -> {
                    Text(stringResource(choiceLabel(step.choice, step.target.kind == DecisionTarget.Comment)), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                    if (step.choice == ContentModerationChoice.Delete) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (reason in DeleteReason.entries) {
                                FilterChip(selected = step.reason == reason, onClick = { onEdit(reason, null) }, label = { Text(reason.text) })
                            }
                        }
                    }
                    val label = when (step.choice) {
                        ContentModerationChoice.Delete -> R.string.moderation_field_text_for_author
                        ContentModerationChoice.ChangeCommunity -> R.string.moderation_field_community
                        ContentModerationChoice.Note -> R.string.moderation_field_note
                        else -> R.string.moderation_field_warning
                    }
                    Field(label, step.text, singleLine = step.choice == ContentModerationChoice.ChangeCommunity) { onEdit(null, it) }
                    if (step.invalid) Text(stringResource(R.string.moderation_content_invalid), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                    Button(onClick = onSubmit, modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.moderation_decide_review)) }
                }
            }
            OutlinedButton(onClick = onClose, modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.moderation_decide_close)) }
        }
    }
}
