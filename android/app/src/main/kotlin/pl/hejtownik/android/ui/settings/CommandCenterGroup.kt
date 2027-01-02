package pl.hejtownik.android.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import pl.hejtownik.android.R
import pl.hejtownik.android.commandcenter.CommandCenterWidget
import pl.hejtownik.android.commandcenter.WidgetLayout
import pl.hejtownik.android.settings.CommandCenterSettings
import pl.hejtownik.core.livewatch.LiveProfile
import pl.hejtownik.designsystem.component.HejtoSettingsChevron
import pl.hejtownik.designsystem.component.HejtoSettingsControlRow
import pl.hejtownik.designsystem.component.HejtoSettingsRow
import pl.hejtownik.designsystem.component.HejtoStepSlider
import pl.hejtownik.designsystem.component.HejtoSwitchRow
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.MinTouchTarget

private val Profiles = listOf(LiveProfile.Oszczedny, LiveProfile.Zwykly, LiveProfile.Czujny)

private val DayCaps: List<Int?> = listOf(null, 500, 1_000, 2_000, 3_000, 5_000)

internal fun commandCenterGroup(scope: SettingsGroupScope) = SettingsGroup(
    id = SettingsGroupIds.CommandCenter,
    titleRes = R.string.settings_section_command_center,
    content = { CommandCenterRows(scope.state.moderator, scope.state.admin, scope.state.local.commandCenter, scope.actions) },
)

@Composable
private fun ColumnScope.CommandCenterRows(staff: Boolean, admin: Boolean, settings: CommandCenterSettings, actions: SettingsActions) {
    if (staff) ProfileRow(settings.profile, actions)
    if (staff) DayCapRow(settings.dayCap, actions)
    if (staff) WidgetsRow(WidgetLayout.of(settings.widgetOrder, settings.hiddenWidgets), actions)
    if (admin) StaffBreakdownRow(settings.staffBreakdown, actions)
    if (staff) WordsRow(actions)
    if (staff) ClearDataRow(actions)
    HejtoSettingsRow(
        title = stringResource(R.string.settings_command_center_demo),
        supportingText = stringResource(R.string.settings_command_center_demo_hint),
        infoNote = stringResource(R.string.settings_command_center_demo_note),
        onClick = actions.onOpenCommandCenterDemo,
        trailing = { HejtoSettingsChevron() },
        icon = HejtoIcons.Visibility,
        keywords = stringResource(R.string.settings_command_center_demo_keywords),
    )
}

@Composable
private fun ColumnScope.StaffBreakdownRow(on: Boolean, actions: SettingsActions) {
    HejtoSwitchRow(
        label = stringResource(R.string.settings_command_center_breakdown),
        checked = on,
        onCheckedChange = actions.onStaffBreakdown,
        icon = HejtoIcons.BarChart,
        supportingText = stringResource(R.string.settings_command_center_breakdown_hint),
        keywords = stringResource(R.string.settings_command_center_breakdown_keywords),
    )
}

@Composable
private fun ColumnScope.ClearDataRow(actions: SettingsActions) {
    var asking by rememberSaveable { mutableStateOf(false) }
    HejtoSettingsRow(
        title = stringResource(R.string.settings_command_center_clear),
        supportingText = stringResource(R.string.settings_command_center_clear_hint),
        infoNote = stringResource(R.string.settings_command_center_clear_note),
        onClick = { asking = true },
        trailing = { HejtoSettingsChevron() },
        icon = HejtoIcons.Restart,
        keywords = stringResource(R.string.settings_command_center_clear_keywords),
    )
    if (asking) {
        val close = { asking = false }
        AlertDialog(
            onDismissRequest = close,
            title = { Text(stringResource(R.string.settings_command_center_clear_title)) },
            text = { Text(stringResource(R.string.settings_command_center_clear_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        close()
                        actions.onClearCommandCenterData()
                    },
                ) { Text(stringResource(R.string.settings_command_center_clear_confirm)) }
            },
            dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.settings_choice_cancel)) } },
        )
    }
}

@Composable
private fun ColumnScope.WordsRow(actions: SettingsActions) {
    HejtoSettingsRow(
        title = stringResource(R.string.settings_command_center_words),
        supportingText = stringResource(R.string.settings_command_center_words_hint),
        infoNote = stringResource(R.string.settings_command_center_words_note),
        onClick = actions.onOpenWatchEditor,
        trailing = { HejtoSettingsChevron() },
        icon = HejtoIcons.FormatBullets,
        keywords = stringResource(R.string.settings_command_center_words_keywords),
    )
}

@Composable
private fun ColumnScope.ProfileRow(profile: LiveProfile, actions: SettingsActions) {
    HejtoSettingsControlRow(
        title = stringResource(R.string.settings_command_center_profile),
        icon = HejtoIcons.BarChart,
        supportingText = stringResource(R.string.settings_command_center_profile_hint),
        keywords = stringResource(R.string.settings_command_center_keywords),
    ) {
        SegmentedSetting(
            choices = Profiles,
            selected = profile,
            labels = listOf(
                stringResource(R.string.command_center_profile_saving),
                stringResource(R.string.command_center_profile_normal),
                stringResource(R.string.command_center_profile_alert),
            ),
            onSelect = actions.onCommandCenterProfile,
            groupLabel = stringResource(R.string.settings_command_center_profile),
        )
    }
}

@Composable
private fun ColumnScope.DayCapRow(cap: Int?, actions: SettingsActions) {
    val profileLabel = stringResource(R.string.settings_command_center_daycap_profile)
    val labels = DayCaps.map { it?.let { value -> "%,d".format(java.util.Locale.forLanguageTag("pl-PL"), value) } ?: profileLabel }
    HejtoSettingsControlRow(
        title = stringResource(R.string.settings_command_center_daycap),
        icon = HejtoIcons.BarChart,
        supportingText = stringResource(R.string.settings_command_center_daycap_hint),
        keywords = stringResource(R.string.settings_command_center_daycap_keywords),
    ) {
        HejtoStepSlider(
            labels = labels,
            selectedIndex = DayCaps.indexOf(cap).coerceAtLeast(0),
            onSelect = { actions.onCommandCenterDayCap(DayCaps[it]) },
            groupLabel = stringResource(R.string.settings_command_center_daycap),
        )
    }
}

@Composable
private fun ColumnScope.WidgetsRow(layout: WidgetLayout, actions: SettingsActions) {
    var open by rememberSaveable { mutableStateOf(false) }
    HejtoSettingsRow(
        title = stringResource(R.string.settings_command_center_widgets),
        supportingText = stringResource(R.string.settings_command_center_widgets_hint),
        infoNote = stringResource(R.string.settings_command_center_widgets_note),
        onClick = { open = true },
        trailing = { HejtoSettingsChevron() },
        icon = HejtoIcons.FormatBullets,
        keywords = stringResource(R.string.settings_command_center_widgets_keywords),
    )
    if (open) WidgetLayoutDialog(layout, onChange = actions.onCommandCenterLayout, onClose = { open = false })
}

@Composable
internal fun WidgetLayoutDialog(layout: WidgetLayout, onChange: (WidgetLayout) -> Unit, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.settings_command_center_widgets_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                layout.order.forEachIndexed { index, widget ->
                    WidgetLayoutRow(widget, shown = !layout.isHidden(widget), first = index == 0, last = index == layout.order.lastIndex, onChange = { onChange(it(layout)) })
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.settings_command_center_widgets_done)) } },
        dismissButton = {
            TextButton(onClick = { onChange(WidgetLayout()) }, modifier = Modifier.heightIn(min = MinTouchTarget)) {
                Text(stringResource(R.string.settings_command_center_widgets_reset))
            }
        },
    )
}

@Composable
private fun WidgetLayoutRow(widget: CommandCenterWidget, shown: Boolean, first: Boolean, last: Boolean, onChange: ((WidgetLayout) -> WidgetLayout) -> Unit) {
    val name = stringResource(widget.nameRes())
    Row(Modifier.fillMaxWidth().heightIn(min = MinTouchTarget), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
        Row(
            Modifier.weight(1f).heightIn(min = MinTouchTarget).toggleable(value = shown, role = Role.Switch, onValueChange = { onChange { it.toggle(widget) } }),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s),
        ) {
            Switch(checked = shown, onCheckedChange = null)
            Text(name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        }
        IconButton(onClick = { onChange { it.moveUp(widget) } }, enabled = !first, modifier = Modifier.size(MinTouchTarget)) {
            Icon(HejtoIcons.ExpandLess, contentDescription = stringResource(R.string.settings_command_center_widgets_up, name))
        }
        IconButton(onClick = { onChange { it.moveDown(widget) } }, enabled = !last, modifier = Modifier.size(MinTouchTarget)) {
            Icon(HejtoIcons.ExpandMore, contentDescription = stringResource(R.string.settings_command_center_widgets_down, name))
        }
    }
}

internal fun CommandCenterWidget.nameRes(): Int = when (this) {
    CommandCenterWidget.Pulse -> R.string.command_center_widget_name_pulse
    CommandCenterWidget.ReportQueue -> R.string.command_center_widget_name_queue
    CommandCenterWidget.WatchFeed -> R.string.command_center_widget_name_watch
    CommandCenterWidget.HotThreads -> R.string.command_center_widget_name_threads
    CommandCenterWidget.NewContent -> R.string.command_center_widget_name_stream
    CommandCenterWidget.StaffActivity -> R.string.command_center_widget_name_staff
    CommandCenterWidget.HotSpots -> R.string.command_center_widget_name_spots
    CommandCenterWidget.Trends -> R.string.command_center_widget_name_trends
    CommandCenterWidget.ActionLog -> R.string.command_center_widget_name_log
}
