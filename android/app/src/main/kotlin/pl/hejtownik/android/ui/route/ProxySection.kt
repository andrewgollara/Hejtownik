package pl.hejtownik.android.ui.route

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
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
import pl.hejtownik.android.R
import pl.hejtownik.android.route.RouteAvailability
import pl.hejtownik.android.route.RouteSettingsUi
import pl.hejtownik.android.route.RouteUnavailable
import pl.hejtownik.android.route.proxy.ProxyEditUi
import pl.hejtownik.android.route.proxy.ProxySetup
import pl.hejtownik.android.route.proxyRejectRes
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.MinTouchTarget

internal fun RouteSettingsUi.hasProxy(): Boolean = proxy != RouteAvailability.Unavailable(RouteUnavailable.NotInThisVersion)

internal fun LazyListScope.proxyItems(state: RouteSettingsUi, typed: String, onTypedChange: (String) -> Unit, onSave: () -> Unit, onDelete: () -> Unit) {
    if (!state.hasProxy()) return
    item(key = "#proxy") {
        Column(verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
            Text(text = stringResource(R.string.route_proxy_heading), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            Text(
                text = when (val setup = state.proxySetup) {
                    ProxySetup.None -> stringResource(R.string.route_proxy_none)
                    ProxySetup.Invalid -> stringResource(R.string.route_proxy_invalid)
                    is ProxySetup.Saved -> stringResource(R.string.route_proxy_saved, setup.endpoint.text())
                },
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            ProxyBody(stringResource(R.string.route_proxy_requirements))
            ProxyBody(stringResource(R.string.route_proxy_scope))
            OutlinedTextField(
                value = typed,
                onValueChange = onTypedChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.route_proxy_label)) },
                singleLine = true,

                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
            )
            Column(verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
                Button(onClick = onSave, enabled = typed.isNotBlank(), modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.route_proxy_save)) }
                if (state.proxySetup !is ProxySetup.None) {
                    OutlinedButton(onClick = onDelete, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.route_proxy_delete)) }
                }
            }
        }
    }
}

@Composable
internal fun ProxyDialogs(state: RouteSettingsUi, onConfirm: () -> Unit, onCancel: () -> Unit) {
    when (val shown = state.proxyEdit) {
        ProxyEditUi.None -> Unit
        is ProxyEditUi.Rejected -> ProxyRefusal(onClose = onCancel) { Text(stringResource(proxyRejectRes(shown.kind)), style = MaterialTheme.typography.bodyMedium) }
        ProxyEditUi.NotSaved -> ProxyRefusal(onClose = onCancel) { Text(stringResource(R.string.route_proxy_not_saved), style = MaterialTheme.typography.bodyMedium) }
        is ProxyEditUi.Confirm -> AlertDialog(
            onDismissRequest = onCancel,
            title = { Text(stringResource(R.string.route_proxy_confirm_title)) },
            text = { Text(stringResource(R.string.route_proxy_confirm_text, shown.endpoint.text()), style = MaterialTheme.typography.bodyMedium) },

            confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.route_proxy_confirm_ok)) } },
            dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.route_proxy_confirm_cancel)) } },
        )
    }
}

@Composable
private fun ProxyRefusal(onClose: () -> Unit, content: @Composable () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.route_proxy_reject_title)) },
        text = { Column(modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) { content() } },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.route_proxy_reject_close)) } },
    )
}

@Composable
private fun ProxyBody(text: String) {
    Text(text = text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
