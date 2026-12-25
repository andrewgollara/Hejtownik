package pl.hejtownik.android.ui.route

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import pl.hejtownik.android.R
import pl.hejtownik.android.route.RouteAvailability
import pl.hejtownik.android.route.RouteSettingsUi
import pl.hejtownik.android.route.RouteUnavailable
import pl.hejtownik.android.route.rejectRes
import pl.hejtownik.android.route.wg.WgImportUi
import pl.hejtownik.android.route.wg.WgSetup
import pl.hejtownik.android.route.wg.WgSummary
import pl.hejtownik.android.ui.SecureWindowWhile
import pl.hejtownik.core.route.RouteBlock
import pl.hejtownik.core.route.RouteMode
import pl.hejtownik.core.route.RouteState
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.MinTouchTarget

internal fun RouteSettingsUi.hasWireGuard(): Boolean = wireGuard != RouteAvailability.Unavailable(RouteUnavailable.NotInThisVersion)

internal fun LazyListScope.wireGuardItems(
    state: RouteSettingsUi,
    onPaste: () -> Unit,
    onPickFile: () -> Unit,
    onDeleteConfig: () -> Unit,
    onConsent: () -> Unit,
) {
    if (!state.hasWireGuard()) return
    val view = state.view
    if (view.mode == RouteMode.WireGuard && view.state == RouteState.Blocked(RouteBlock.ConsentNeeded)) {
        item(key = "#wg-consent") {
            Column(verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
                SectionHeading(stringResource(R.string.route_wg_consent_title))
                BodyText(stringResource(R.string.route_wg_consent_text))
                Button(onClick = onConsent, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.route_wg_consent_button)) }
            }
        }
    }
    item(key = "#wg-config") {
        Column(verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
            SectionHeading(stringResource(R.string.route_wg_heading))
            when (val setup = state.wgSetup) {
                WgSetup.Loading -> Unit
                WgSetup.None -> BodyText(stringResource(R.string.route_wg_none))
                WgSetup.Invalid -> BodyText(stringResource(R.string.route_wg_invalid))
                is WgSetup.Saved -> SummaryLines(setup.summary, savedNote = true)
            }
            BodyText(stringResource(R.string.route_wg_requirements))
            BodyText(stringResource(R.string.route_wg_poke_note))
            Column(verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
                Button(onClick = onPaste, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.route_wg_paste)) }
                OutlinedButton(onClick = onPickFile, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.route_wg_file)) }
                if (state.wgSetup is WgSetup.Saved || state.wgSetup == WgSetup.Invalid) {
                    OutlinedButton(onClick = onDeleteConfig, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.route_wg_delete)) }
                }
            }
        }
    }
}

@Composable
private fun SummaryLines(summary: WgSummary, savedNote: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
        Text(stringResource(R.string.route_wg_summary_endpoint, summary.endpoint), style = MaterialTheme.typography.bodyMedium)
        Text(stringResource(R.string.route_wg_summary_key, summary.publicKey), style = MaterialTheme.typography.bodyMedium)
        Text(stringResource(R.string.route_wg_summary_dns, summary.dns.joinToString(", ")), style = MaterialTheme.typography.bodyMedium)
        Text(stringResource(R.string.route_wg_summary_allowed, summary.allowedIps.joinToString(", ")), style = MaterialTheme.typography.bodyMedium)
        if (savedNote) BodyText(stringResource(R.string.route_wg_saved_note))
    }
}

@Composable
internal fun WireGuardDialogs(
    state: RouteSettingsUi,
    pasting: Boolean,
    pasted: String,
    onPastedChange: (String) -> Unit,
    onDismissPaste: () -> Unit,
    onNext: () -> Unit,
    onConfirmImport: () -> Unit,
    onCancelImport: () -> Unit,
    confirmingDelete: Boolean = false,
    onConfirmDelete: () -> Unit = {},
    onDismissDelete: () -> Unit = {},
) {

    SecureWindowWhile(secure = pasting)
    if (pasting) {
        AlertDialog(
            onDismissRequest = onDismissPaste,
            properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
            title = { Text(stringResource(R.string.route_wg_paste_title)) },
            text = {
                OutlinedTextField(
                    value = pasted,
                    onValueChange = onPastedChange,
                    label = { Text(stringResource(R.string.route_wg_paste_label)) },
                    minLines = 6,
                    maxLines = 12,
                    visualTransformation = SecretLineMask,

                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                )
            },
            confirmButton = { TextButton(onClick = onNext, enabled = pasted.isNotBlank()) { Text(stringResource(R.string.route_wg_paste_next)) } },
            dismissButton = { TextButton(onClick = onDismissPaste) { Text(stringResource(R.string.route_wg_cancel)) } },
        )
    }

    if (confirmingDelete) {
        AlertDialog(
            onDismissRequest = onDismissDelete,
            title = { Text(stringResource(R.string.route_wg_delete_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
                    Text(stringResource(R.string.route_wg_delete_text), style = MaterialTheme.typography.bodyMedium)
                    if (state.view.mode == RouteMode.WireGuard) Text(stringResource(R.string.route_wg_delete_active), style = MaterialTheme.typography.bodyMedium)
                }
            },
            confirmButton = { TextButton(onClick = onConfirmDelete) { Text(stringResource(R.string.route_wg_delete_confirm)) } },
            dismissButton = { TextButton(onClick = onDismissDelete) { Text(stringResource(R.string.route_wg_cancel)) } },
        )
    }
    when (val shown = state.wgImport) {
        null -> Unit
        is WgImportUi.Preview -> AlertDialog(
            onDismissRequest = onCancelImport,
            title = { Text(stringResource(R.string.route_wg_preview_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
                    SummaryLines(shown.summary, savedNote = false)
                    BodyText(stringResource(R.string.route_wg_preview_note))
                }
            },
            confirmButton = { TextButton(onClick = onConfirmImport) { Text(stringResource(R.string.route_wg_save)) } },
            dismissButton = { TextButton(onClick = onCancelImport) { Text(stringResource(R.string.route_wg_drop)) } },
        )
        is WgImportUi.Rejected -> RefusalDialog(onClose = onCancelImport) {
            Text(stringResource(rejectRes(shown.reject.kind)), style = MaterialTheme.typography.bodyMedium)
            shown.reject.line?.let { Text(stringResource(R.string.route_wg_reject_line, it), style = MaterialTheme.typography.bodyMedium) }
        }
        WgImportUi.NotSaved -> RefusalDialog(onClose = onCancelImport) {
            Text(stringResource(R.string.route_wg_not_saved), style = MaterialTheme.typography.bodyMedium)
        }
        WgImportUi.Unreadable -> RefusalDialog(onClose = onCancelImport) {
            Text(stringResource(R.string.route_wg_unreadable), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun RefusalDialog(onClose: () -> Unit, content: @Composable () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.route_wg_reject_title)) },
        text = {
            Column(
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs),
            ) { content() }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.route_wg_reject_close)) } },
    )
}

@Composable
private fun SectionHeading(text: String) {
    Text(text = text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
}

@Composable
private fun BodyText(text: String) {
    Text(text = text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
