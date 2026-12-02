@file:OptIn(ExperimentalMaterial3Api::class)

package pl.hejtownik.android.ui.useractions

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.hejtownik.android.R
import pl.hejtownik.android.useractions.ReportPhase
import pl.hejtownik.android.useractions.ReportUiState
import pl.hejtownik.android.useractions.ReportViewModel
import pl.hejtownik.core.repo.REPORT_TEXT_MAX_LENGTH
import pl.hejtownik.core.repo.ReportReason
import pl.hejtownik.core.repo.ReportTarget
import pl.hejtownik.designsystem.component.HejtoSheetDefaults
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.MinTouchTarget

@Composable
fun ReportHost(viewModel: ReportViewModel, onRequireLogin: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val current = state ?: return

    val sending by rememberUpdatedState(current.phase == ReportPhase.Sending)
    val sheetState = rememberModalBottomSheetState(confirmValueChange = { it != SheetValue.Hidden || !sending })
    ModalBottomSheet(
        onDismissRequest = viewModel::dismiss,
        sheetState = sheetState,
        containerColor = HejtoSheetDefaults.containerColor,
        tonalElevation = HejtoSheetDefaults.tonalElevation,
        scrimColor = HejtoSheetDefaults.scrimColor,
    ) {
        ReportSheetContent(
            state = current,
            onChoose = viewModel::choose,
            onDetails = viewModel::setDetails,
            onReview = viewModel::review,
            onBack = viewModel::backToChoice,
            onSend = { viewModel.submit(onRequireLogin) },
            onClose = viewModel::dismiss,
        )
    }
}

@Composable
fun ReportSheetContent(
    state: ReportUiState,
    onChoose: (ReportReason) -> Unit,
    onDetails: (String) -> Unit,
    onReview: () -> Unit,
    onBack: () -> Unit,
    onSend: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(state.target.titleRes(), *state.target.titleArgs()),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() },
        )
        when (state.phase) {
            ReportPhase.Choosing -> ChooseStep(state, onChoose, onDetails, onReview)
            ReportPhase.Confirming, ReportPhase.Sending -> ConfirmStep(state, onBack, onSend)
            ReportPhase.Sent -> SentStep(state, onClose)
        }
    }
}

@Composable
private fun ChooseStep(state: ReportUiState, onChoose: (ReportReason) -> Unit, onDetails: (String) -> Unit, onReview: () -> Unit) {
    Text(text = stringResource(R.string.report_choose), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Column(Modifier.selectableGroup()) {
        for (reason in ReportReason.entries) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = MinTouchTarget)
                    .selectable(selected = state.reason == reason, onClick = { onChoose(reason) }, role = Role.RadioButton)
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RadioButton(selected = state.reason == reason, onClick = null)
                Column(Modifier.weight(1f)) {
                    Text(text = stringResource(reason.labelRes()), style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = stringResource(reason.hintRes()),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
    if (state.reason == ReportReason.Other) {
        OutlinedTextField(
            value = state.details,
            onValueChange = onDetails,
            label = { Text(stringResource(R.string.report_other_label)) },
            supportingText = {
                Text(stringResource(R.string.note_editor_counter, state.details.length, REPORT_TEXT_MAX_LENGTH))
            },
            isError = state.details.isBlank(),
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Text, capitalization = KeyboardCapitalization.Sentences),
            minLines = 3,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    Button(onClick = onReview, enabled = state.canReview, modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTarget)) {
        Text(stringResource(R.string.report_next))
    }
}

@Composable
private fun ConfirmStep(state: ReportUiState, onBack: () -> Unit, onSend: () -> Unit) {
    val sending = state.phase == ReportPhase.Sending
    val reason = state.reason
    Text(text = stringResource(R.string.report_confirm_title), style = MaterialTheme.typography.titleMedium)
    Text(text = stringResource(state.target.confirmRes(), *state.target.titleArgs()), style = MaterialTheme.typography.bodyMedium)
    if (reason != null) {
        Text(text = stringResource(R.string.report_confirm_reason, stringResource(reason.labelRes())), style = MaterialTheme.typography.bodyMedium)
        if (reason == ReportReason.Other) {
            Text(text = stringResource(R.string.report_confirm_other, state.details.trim()), style = MaterialTheme.typography.bodyMedium)
        }
    }
    state.refusal?.let { refusal ->
        Text(
            text = refusal.message(),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
    Button(onClick = onSend, enabled = !sending, modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTarget)) {
        Text(stringResource(if (sending) R.string.report_sending else R.string.report_send))
    }
    OutlinedButton(onClick = onBack, enabled = !sending, modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTarget)) {
        Text(stringResource(R.string.report_back))
    }
}

@Composable
private fun SentStep(state: ReportUiState, onClose: () -> Unit) {
    Text(
        text = stringResource(if (state.alreadySent) R.string.report_already_sent else R.string.report_sent_title),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
    if (!state.alreadySent) {
        Text(text = stringResource(R.string.report_sent_text), style = MaterialTheme.typography.bodyMedium)
    }
    Button(onClick = onClose, modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTarget)) {
        Text(stringResource(R.string.report_close))
    }
}

@StringRes
private fun ReportTarget.titleRes(): Int = when (this) {
    is ReportTarget.User -> R.string.report_title_user
    is ReportTarget.Post -> R.string.report_title_post
    is ReportTarget.Comment -> R.string.report_title_comment
}

private fun ReportTarget.titleArgs(): Array<Any> = if (this is ReportTarget.User) arrayOf(username) else emptyArray()

@StringRes
private fun ReportTarget.confirmRes(): Int = when (this) {
    is ReportTarget.User -> R.string.report_confirm_user
    is ReportTarget.Post -> R.string.report_confirm_post
    is ReportTarget.Comment -> R.string.report_confirm_comment
}

@StringRes
internal fun ReportReason.labelRes(): Int = when (this) {
    ReportReason.InappropriateContent -> R.string.report_reason_inappropriate_content
    ReportReason.HarassmentAndAggression -> R.string.report_reason_harassment
    ReportReason.FalseInformation -> R.string.report_reason_false_information
    ReportReason.PrivacyViolation -> R.string.report_reason_privacy
    ReportReason.SpamFlood -> R.string.report_reason_spam
    ReportReason.Other -> R.string.report_reason_other
}

@StringRes
internal fun ReportReason.hintRes(): Int = when (this) {
    ReportReason.InappropriateContent -> R.string.report_reason_inappropriate_content_hint
    ReportReason.HarassmentAndAggression -> R.string.report_reason_harassment_hint
    ReportReason.FalseInformation -> R.string.report_reason_false_information_hint
    ReportReason.PrivacyViolation -> R.string.report_reason_privacy_hint
    ReportReason.SpamFlood -> R.string.report_reason_spam_hint
    ReportReason.Other -> R.string.report_reason_other_hint
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun ReportSheetChoosingPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            ReportSheetContent(
                state = ReportUiState(target = ReportTarget.User("kasia_k"), reason = ReportReason.Other, details = "Podszywa się pod mnie."),
                onChoose = {}, onDetails = {}, onReview = {}, onBack = {}, onSend = {}, onClose = {},
            )
        }
    }
}

@PreviewLightDark
@Composable
private fun ReportSheetSentPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            ReportSheetContent(
                state = ReportUiState(target = ReportTarget.Post("moj-wpis"), phase = ReportPhase.Sent),
                onChoose = {}, onDetails = {}, onReview = {}, onBack = {}, onSend = {}, onClose = {},
            )
        }
    }
}
