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
import pl.hejtownik.designsystem.component.HejtoSwitchRow
import pl.hejtownik.designsystem.icon.HejtoIcons

internal fun hejtoStatsGroup(scope: SettingsGroupScope) = SettingsGroup(
    id = SettingsGroupIds.HejtoStats,
    titleRes = R.string.settings_section_hejtostats,
    content = { HejtoStatsRows(scope.state.stats.enabled, scope.actions) },
)

@Composable
private fun ColumnScope.HejtoStatsRows(enabled: Boolean, actions: SettingsActions) {
    var asking by rememberSaveable { mutableStateOf(false) }
    HejtoSwitchRow(
        label = stringResource(R.string.settings_hejtostats),
        supportingText = stringResource(if (enabled) R.string.settings_hejtostats_on_hint else R.string.settings_hejtostats_off_hint),
        checked = enabled,
        onCheckedChange = { on -> if (on) asking = true else actions.onStatsDisable() },
        icon = HejtoIcons.BarChart,
        keywords = stringResource(R.string.settings_hejtostats_keywords),
    )
    if (asking) {
        val close = { asking = false }
        AlertDialog(
            onDismissRequest = close,
            title = { Text(stringResource(R.string.settings_hejtostats_consent_title)) },
            text = { Text(stringResource(R.string.settings_hejtostats_consent_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        close()
                        actions.onStatsEnable()
                    },
                ) { Text(stringResource(R.string.settings_hejtostats_consent_confirm)) }
            },
            dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.settings_choice_cancel)) } },
        )
    }
}
