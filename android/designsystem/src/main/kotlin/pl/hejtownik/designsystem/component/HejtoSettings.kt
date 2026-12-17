package pl.hejtownik.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import pl.hejtownik.designsystem.R
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.text.SettingsSearch
import pl.hejtownik.designsystem.theme.HejtoSettingsMetrics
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

class HejtoSettingsFold(val open: Boolean, val label: String, val onToggle: () -> Unit)

@Composable
fun HejtoSettingsHeader(title: String, modifier: Modifier = Modifier, infoNote: String? = null, fold: HejtoSettingsFold? = null) {
    val openState = stringResource(R.string.ds_settings_group_open)
    val foldedState = stringResource(R.string.ds_settings_group_folded)
    val click = if (fold != null) {
        Modifier
            .clickable(onClickLabel = fold.label, role = Role.Button, onClick = fold.onToggle)
            .semantics(mergeDescendants = true) { stateDescription = if (fold.open) openState else foldedState }
    } else {
        Modifier
    }
    Row(
        modifier = modifier.fillMaxWidth().heightIn(min = HejtoSettingsMetrics.rowMinHeight).then(click),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f).padding(start = HejtoSettingsMetrics.headerIndent), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f, fill = false).semantics { heading() },
            )
            if (infoNote != null) HejtoInfoNote(title = title, note = infoNote)
        }
        if (fold != null) {
            Icon(
                imageVector = if (fold.open) HejtoIcons.ExpandLess else HejtoIcons.ExpandMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .padding(end = HejtoSettingsMetrics.groupMargin)
                    .size(HejtoSettingsMetrics.chevronBadge)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape)
                    .padding(HejtoSpacing.xs),
            )
        } else {
            Spacer(Modifier.width(HejtoSettingsMetrics.headerIndent))
        }
    }
}

@Composable
fun HejtoSettingsGroupSurface(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.padding(horizontal = HejtoSettingsMetrics.groupMargin).fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            Modifier.padding(horizontal = HejtoSettingsMetrics.groupPaddingHorizontal, vertical = HejtoSettingsMetrics.groupPaddingVertical),
            verticalArrangement = Arrangement.spacedBy(HejtoSettingsMetrics.rowGap),
            content = content,
        )
    }
}

@Composable
fun HejtoSettingsLeadingIcon(icon: ImageVector, alpha: Float = 1f) {
    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha))
}

@Composable
internal fun SettingsRowFrame(
    title: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    iconAlpha: Float = 1f,
    titleColor: Color = Color.Unspecified,
    supportingText: String? = null,
    supportingColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    supportingModifier: Modifier = Modifier,
    infoNote: String? = null,
    compact: Boolean = false,
    belowText: @Composable ColumnScope.() -> Unit = {},
    end: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth().heightIn(min = if (compact) 0.dp else HejtoSettingsMetrics.rowMinHeight),

        verticalAlignment = if (compact) Alignment.Top else Alignment.CenterVertically,
    ) {
        if (icon != null) {
            if (compact) {
                val line = with(LocalDensity.current) { MaterialTheme.typography.bodyLarge.lineHeight.toDp() }
                Box(Modifier.heightIn(min = line), contentAlignment = Alignment.Center) { HejtoSettingsLeadingIcon(icon, iconAlpha) }
            } else {
                HejtoSettingsLeadingIcon(icon, iconAlpha)
            }
            Spacer(Modifier.width(HejtoSettingsMetrics.rowPartsGap))
        }
        Column(Modifier.weight(1f).padding(vertical = if (compact) 0.dp else HejtoSettingsMetrics.rowTextPadding)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(text = title, style = MaterialTheme.typography.bodyLarge, color = titleColor, modifier = Modifier.weight(1f, fill = false))
                if (infoNote != null) {
                    HejtoInfoNote(title = title, note = infoNote, modifier = Modifier.padding(start = HejtoSpacing.xs), size = HejtoSettingsMetrics.infoIcon)
                }
            }
            if (supportingText != null) {
                Text(
                    text = breakableAtDotsAndSlashes(supportingText),
                    style = MaterialTheme.typography.bodyMedium,
                    color = supportingColor,
                    modifier = Modifier.testTag(SettingsCaptionTag).then(supportingModifier),
                )
            }
            belowText()
        }
        if (end != null) {
            Spacer(Modifier.width(HejtoSettingsMetrics.rowPartsGap))
            end()
        }
    }
}

internal fun breakableAtDotsAndSlashes(text: String): String = text.replace(AddressSeparator, "$1\u200B")

private val AddressSeparator = Regex("(?<=[\\p{L}\\p{N}])([./])(?=[\\p{L}\\p{N}])")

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
    Column(modifier.fillMaxWidth().padding(vertical = HejtoSettingsMetrics.controlRowPadding)) {
        Column(Modifier.fillMaxWidth().testTag(SettingsControlRowTag), verticalArrangement = Arrangement.spacedBy(HejtoSettingsMetrics.controlGap)) {
            SettingsRowFrame(
                title = title,
                modifier = Modifier.semantics(mergeDescendants = true) {},
                icon = icon,
                supportingText = supportingText,
                infoNote = infoNote,
                compact = true,
            )
            control()
        }
    }
}

const val SettingsControlRowTag = "settings-control-row"

@Composable
fun HejtoSettingsSubheading(text: String, modifier: Modifier = Modifier, infoNote: String? = null) {
    if (LocalSettingsQuery.current != null) return
    Row(
        modifier = modifier.fillMaxWidth().padding(top = HejtoSettingsMetrics.subheadingTop, bottom = HejtoSettingsMetrics.subheadingBottom),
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
        modifier = modifier.fillMaxWidth().padding(vertical = HejtoSettingsMetrics.noteVerticalPadding),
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
    val interaction = if (onClick != null) {
        modifier.clickable(onClickLabel = onClickLabel, role = Role.Button, onClick = onClick)
    } else {
        modifier.semantics(mergeDescendants = true) {}
    }

    val stackValue = value != null && settingsValueGoesUnderText(value, LocalDensity.current.fontScale, hasInfo = infoNote != null)
    val endValue = value != null && !stackValue
    SettingsRowFrame(
        title = title,
        modifier = interaction,
        icon = icon,
        supportingText = supportingText,
        supportingModifier = if (announceSupportingChanges) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier,
        infoNote = infoNote,
        belowText = {
            if (value != null && stackValue) {
                Text(text = value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
            }
        },
        end = if (endValue || trailing != null) {
            {
                if (value != null && endValue) {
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
        } else {
            null
        },
    )
}

internal fun settingsValueGoesUnderText(value: String, fontScale: Float, hasInfo: Boolean = false): Boolean =
    value.length > (if (hasInfo) StackedValueLengthWithInfo else StackedValueLength) || fontScale > StackedValueFontScale

private const val StackedValueLength = 16

private const val StackedValueLengthWithInfo = 12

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
