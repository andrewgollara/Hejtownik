package pl.hejtownik.android.ui.settings

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import pl.hejtownik.android.R
import pl.hejtownik.designsystem.component.HejtoSettingsChevron
import pl.hejtownik.designsystem.component.HejtoSettingsRow
import pl.hejtownik.designsystem.component.HejtoSwitchRow
import pl.hejtownik.designsystem.icon.HejtoIcons

private enum class TinderDialog { None, Consent, Delete }

internal fun tinderGroup(scope: SettingsGroupScope) = SettingsGroup(
    id = SettingsGroupIds.Tinder,
    titleRes = R.string.settings_section_tinder,
    content = { TinderRows(scope.state.tinder.enabled, scope.actions) },
)

@Composable
private fun ColumnScope.TinderRows(enabled: Boolean, actions: SettingsActions) {
    var dialog by rememberSaveable { mutableStateOf(TinderDialog.None) }
    HejtoSwitchRow(
        label = stringResource(R.string.settings_tinder),
        supportingText = stringResource(if (enabled) R.string.settings_tinder_on_hint else R.string.settings_tinder_off_hint),
        infoNote = stringResource(R.string.settings_tinder_note),
        checked = enabled,
        onCheckedChange = { on -> if (on) dialog = TinderDialog.Consent else actions.onTinderDisable() },
        icon = HejtoIcons.Star,
        keywords = stringResource(R.string.settings_tinder_keywords),
    )
    if (enabled) {
        HejtoSettingsRow(
            title = stringResource(R.string.settings_tinder_words),
            onClick = actions.onOpenTinderWords,
            trailing = { HejtoSettingsChevron() },
            icon = HejtoIcons.Edit,
            keywords = stringResource(R.string.settings_tinder_keywords),
        )
        HejtoSettingsRow(
            title = stringResource(R.string.settings_tinder_delete),
            onClick = { dialog = TinderDialog.Delete },
            icon = HejtoIcons.Close,
            keywords = stringResource(R.string.settings_tinder_keywords),
        )
    }
    val close = { dialog = TinderDialog.None }
    when (dialog) {
        TinderDialog.None -> Unit
        TinderDialog.Consent -> AlertDialog(
            onDismissRequest = close,
            title = { Text(stringResource(R.string.settings_tinder_consent_title)) },
            text = { Text(stringResource(R.string.settings_tinder_consent_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        close()
                        actions.onTinderEnable()
                    },
                ) { Text(stringResource(R.string.settings_tinder_consent_confirm)) }
            },
            dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.settings_choice_cancel)) } },
        )
        TinderDialog.Delete -> AlertDialog(
            onDismissRequest = close,
            title = { Text(stringResource(R.string.settings_tinder_delete_title)) },
            text = { Text(stringResource(R.string.settings_tinder_delete_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        close()
                        actions.onTinderDeleteData()
                    },
                ) { Text(stringResource(R.string.settings_tinder_delete_confirm)) }
            },
            dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.settings_choice_cancel)) } },
        )
    }
}
