@file:OptIn(ExperimentalMaterial3Api::class)

package pl.hejtownik.android.ui.messages

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import pl.hejtownik.android.R
import pl.hejtownik.android.messages.BubbleOfferState
import pl.hejtownik.designsystem.component.HejtoSheetDefaults
import pl.hejtownik.designsystem.theme.HejtownikTheme

@Composable
fun BubbleOfferSheet(
    state: BubbleOfferState,
    onYes: () -> Unit,
    onNo: () -> Unit,
    onOpenSystemSettings: () -> Unit,
    onDone: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = { if (state == BubbleOfferState.Asking) onNo() else onDone() },
        containerColor = HejtoSheetDefaults.containerColor,
        tonalElevation = HejtoSheetDefaults.tonalElevation,
        scrimColor = HejtoSheetDefaults.scrimColor,
    ) {
        BubbleOfferContent(state = state, onYes = onYes, onNo = onNo, onOpenSystemSettings = onOpenSystemSettings, onDone = onDone)
    }
}

@Composable
fun BubbleOfferContent(
    state: BubbleOfferState,
    onYes: () -> Unit,
    onNo: () -> Unit,
    onOpenSystemSettings: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (state == BubbleOfferState.EnabledButSystemOff) {
            Text(
                text = stringResource(R.string.bubble_offer_system_off),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = stringResource(R.string.bubble_offer_system_off_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(onClick = onOpenSystemSettings, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                Text(stringResource(R.string.bubble_offer_open_settings))
            }
            TextButton(onClick = onDone, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.bubble_offer_done)) }
        } else {
            Text(
                text = stringResource(R.string.bubble_offer_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() },
            )

            Text(
                text = stringResource(R.string.bubble_offer_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(onClick = onYes, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) { Text(stringResource(R.string.bubble_offer_yes)) }
            OutlinedButton(onClick = onNo, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.bubble_offer_no)) }
        }
    }
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun BubbleOfferAskingPreview() {
    HejtownikTheme {
        Surface { BubbleOfferContent(state = BubbleOfferState.Asking, onYes = {}, onNo = {}, onOpenSystemSettings = {}, onDone = {}) }
    }
}

@PreviewLightDark
@Composable
private fun BubbleOfferSystemOffPreview() {
    HejtownikTheme {
        Surface { BubbleOfferContent(state = BubbleOfferState.EnabledButSystemOff, onYes = {}, onNo = {}, onOpenSystemSettings = {}, onDone = {}) }
    }
}
