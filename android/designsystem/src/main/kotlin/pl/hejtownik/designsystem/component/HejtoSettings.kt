package pl.hejtownik.designsystem.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.text.SettingsSearch
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.MinTouchTarget

@Composable
fun HejtoSettingsSection(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxWidth()) {
        HejtoSettingsHeader(title)
        HejtoSettingsGroupSurface(content = content)
    }
}

val LocalSettingsQuery = compositionLocalOf<String?> { null }

@Composable
internal fun settingsRowShown(title: String, supportingText: String?, keywords: String, infoNote: String? = null): Boolean {
    val query = LocalSettingsQuery.current ?: return true
    return SettingsSearch.matches(query, title, listOfNotNull(supportingText, infoNote).joinToString(" ").ifEmpty { null }, keywords)
}

@Composable
fun HejtoSettingsHeader(title: String, modifier: Modifier = Modifier, infoNote: String? = null) {
    Row(
        modifier = modifier.padding(start = HejtoSpacing.xxl, end = HejtoSpacing.xxl, top = HejtoSpacing.l, bottom = HejtoSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f, fill = false).semantics { heading() },
        )
        if (infoNote != null) HejtoInfoNote(title = title, note = infoNote)
    }
}

@Composable
fun HejtoSettingsGroupSurface(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.padding(horizontal = HejtoSpacing.l).fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(Modifier.padding(horizontal = HejtoSpacing.l, vertical = HejtoSpacing.xs), content = content)
    }
}

@Composable
fun HejtoSettingsLeadingIcon(icon: ImageVector, alpha: Float = 1f) {
    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha))
}

@Composable
fun HejtoSettingsControlRow(
    title: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    supportingText: String? = null,
    keywords: String = "",
    infoNote: String? = null,
    control: @Composable ColumnScope.() -> Unit,
) {
    if (!settingsRowShown(title, supportingText, keywords, infoNote)) return
    Column(modifier.fillMaxWidth().padding(vertical = HejtoSpacing.s), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.l),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        ) {
            if (icon != null) HejtoSettingsLeadingIcon(icon)
            Column(Modifier.weight(1f)) {
                HejtoTitleWithInfo(title = title, note = infoNote)
                if (supportingText != null) {
                    Text(
                        text = supportingText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag(SettingsCaptionTag),
                    )
                }
            }
        }
        control()
    }
}

@Composable
fun HejtoSettingsSubheading(text: String, modifier: Modifier = Modifier, infoNote: String? = null) {
    if (LocalSettingsQuery.current != null) return
    Row(
        modifier = modifier.fillMaxWidth().padding(top = HejtoSpacing.m, bottom = HejtoSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f, fill = false).semantics { heading() },
        )
        if (infoNote != null) HejtoInfoNote(title = text, note = infoNote)
    }
}

@Composable
fun HejtoSettingsNote(text: String, modifier: Modifier = Modifier) {
    if (LocalSettingsQuery.current != null) return
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.fillMaxWidth().padding(vertical = HejtoSpacing.s),
    )
}

@Composable
fun HejtoSettingsRow(
    title: String,
    modifier: Modifier = Modifier,
    supportingText: String? = null,
    value: String? = null,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    announceSupportingChanges: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
    icon: ImageVector? = null,
    keywords: String = "",
    infoNote: String? = null,
) {
    if (!settingsRowShown(title, supportingText, keywords, infoNote)) return
    val base = modifier.fillMaxWidth().heightIn(min = MinTouchTarget)
    val interaction = if (onClick != null) {
        base.clickable(onClickLabel = onClickLabel, role = Role.Button, onClick = onClick)
    } else {
        base.semantics(mergeDescendants = true) {}
    }

    val stackValue = value != null && settingsValueGoesUnderText(value, LocalDensity.current.fontScale)
    Row(
        modifier = interaction.padding(vertical = HejtoSpacing.s),
        horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.l),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) HejtoSettingsLeadingIcon(icon)
        Column(Modifier.weight(1f)) {
            HejtoTitleWithInfo(title = title, note = infoNote)
            if (supportingText != null) {
                Text(
                    text = supportingText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag(SettingsCaptionTag).then(
                        if (announceSupportingChanges) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier,
                    ),
                )
            }
            if (value != null && stackValue) {
                Text(text = value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
            }
        }
        if (value != null && !stackValue) {
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.End,

                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 160.dp),
            )
        }
        trailing?.invoke()
    }
}

internal fun settingsValueGoesUnderText(value: String, fontScale: Float): Boolean =
    value.length > StackedValueLength || fontScale > StackedValueFontScale

private const val StackedValueLength = 16

private const val StackedValueFontScale = 1.15f

@Composable
fun HejtoSettingsChevron() {
    Icon(HejtoIcons.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun HejtoSettingsExternalMark() {
    Icon(HejtoIcons.OpenInNew, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
}

data class HejtoChoice<T>(val value: T, val label: String)

@Composable
fun <T> HejtoRadioGroup(
    choices: List<HejtoChoice<T>>,
    selected: T?,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth().selectableGroup()) {
        for (choice in choices) {
            val isSelected = choice.value == selected
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = MinTouchTarget)
                    .selectable(selected = isSelected, role = Role.RadioButton, onClick = { onSelect(choice.value) }),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = isSelected, onClick = null)
                Text(text = choice.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
fun <T> HejtoChoiceDialog(
    title: String,
    choices: List<HejtoChoice<T>>,
    selected: T?,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
    dismissLabel: String,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                HejtoRadioGroup(
                    choices = choices,
                    selected = selected,
                    onSelect = {
                        onSelect(it)
                        onDismiss()
                    },
                )
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(dismissLabel) } },
    )
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun HejtoSettingsPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            var theme by remember { mutableStateOf("dark") }
            var gifs by remember { mutableStateOf(true) }
            Column {
                HejtoSettingsSection(title = "Wygląd") {
                    HejtoRadioGroup(
                        choices = listOf(HejtoChoice("system", "Jak w telefonie"), HejtoChoice("light", "Jasny"), HejtoChoice("dark", "Ciemny")),
                        selected = theme,
                        onSelect = { theme = it },
                    )
                    HejtoSwitchRow(
                        label = "Odtwarzaj GIF-y automatycznie",
                        supportingText = "Animacje ruszają bez klikania.",
                        checked = gifs,
                        onCheckedChange = { gifs = it },
                    )
                }
                HejtoSettingsSection(title = "O aplikacji") {
                    HejtoSettingsRow(title = "Wersja", supportingText = "0.1.0 (1)", onClick = {})
                    HejtoSettingsRow(title = "Licencje open source", supportingText = "Biblioteki, z których zbudowano aplikację.", onClick = {}, trailing = { HejtoSettingsChevron() })
                    HejtoSettingsRow(title = "Domyślne sortowanie", value = "Gorące, 24 godz.", onClick = {})
                }
            }
        }
    }
}
