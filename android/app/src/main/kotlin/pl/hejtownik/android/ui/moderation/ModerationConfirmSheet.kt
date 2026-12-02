package pl.hejtownik.android.ui.moderation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import pl.hejtownik.android.R
import pl.hejtownik.android.moderation.ModerationEffectTexts
import pl.hejtownik.core.moderation.ModerationFlowState
import pl.hejtownik.designsystem.component.HejtoSheetDefaults
import pl.hejtownik.designsystem.theme.MinTouchTarget

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModerationConfirmSheet(
    state: ModerationFlowState.Confirming,
    submitting: Boolean,
    texts: ModerationEffectTexts,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    val sending by rememberUpdatedState(submitting)
    val sheetState = rememberModalBottomSheetState(confirmValueChange = { it != SheetValue.Hidden || !sending })
    ModalBottomSheet(
        onDismissRequest = onCancel,
        sheetState = sheetState,
        containerColor = HejtoSheetDefaults.containerColor,
        tonalElevation = HejtoSheetDefaults.tonalElevation,
        scrimColor = HejtoSheetDefaults.scrimColor,
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.moderation_confirm_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            val effects = state.op.effects
            for (effect in effects) {
                Text(text = texts.describe(effect), style = MaterialTheme.typography.bodyLarge)
            }
            if (effects.any { it.irreversible }) {
                Text(
                    text = stringResource(R.string.moderation_confirm_irreversible),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            val needsSecondTap = state.op.needsSecondTap
            Button(
                onClick = onConfirm,
                enabled = !submitting,
                colors = if (needsSecondTap) ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError) else ButtonDefaults.buttonColors(),
                modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTarget),
            ) {
                Text(
                    stringResource(
                        when {
                            submitting -> R.string.moderation_confirm_sending
                            needsSecondTap && !state.armed -> R.string.moderation_confirm_first
                            needsSecondTap -> R.string.moderation_confirm_second
                            else -> R.string.moderation_confirm_do
                        },
                    ),
                )
            }
            OutlinedButton(onClick = onCancel, enabled = !submitting, modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTarget)) {
                Text(stringResource(R.string.moderation_confirm_cancel))
            }
        }
    }
}
