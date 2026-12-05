package pl.hejtownik.designsystem.component

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import pl.hejtownik.designsystem.R
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.MinTouchTarget

enum class FormatAction { Bold, Italic, Strike, Spoiler, Code, Quote, Bullets, Numbers, CodeBlock, Link }

@Composable
private fun FormatAction.icon(): ImageVector = when (this) {
    FormatAction.Bold -> HejtoIcons.FormatBold
    FormatAction.Italic -> HejtoIcons.FormatItalic
    FormatAction.Strike -> HejtoIcons.FormatStrike
    FormatAction.Spoiler -> HejtoIcons.VisibilityOff
    FormatAction.Code -> HejtoIcons.FormatCode
    FormatAction.Quote -> HejtoIcons.FormatQuote
    FormatAction.Bullets -> HejtoIcons.FormatBullets
    FormatAction.Numbers -> HejtoIcons.FormatNumbers
    FormatAction.CodeBlock -> HejtoIcons.FormatCodeBlock
    FormatAction.Link -> HejtoIcons.Link
}

@Composable
private fun FormatAction.label(): String = stringResource(
    when (this) {
        FormatAction.Bold -> R.string.ds_format_bold
        FormatAction.Italic -> R.string.ds_format_italic
        FormatAction.Strike -> R.string.ds_format_strike
        FormatAction.Spoiler -> R.string.ds_format_spoiler
        FormatAction.Code -> R.string.ds_format_code
        FormatAction.Quote -> R.string.ds_format_quote
        FormatAction.Bullets -> R.string.ds_format_bullets
        FormatAction.Numbers -> R.string.ds_format_numbers
        FormatAction.CodeBlock -> R.string.ds_format_codeblock
        FormatAction.Link -> R.string.ds_format_link
    },
)

@Composable
fun HejtoFormatToolbar(
    active: Set<FormatAction>,
    onAction: (FormatAction) -> Unit,
    canUndo: Boolean,
    canRedo: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    notice: String? = null,
) {
    val group = stringResource(R.string.ds_format_group)
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .semantics {
                    isTraversalGroup = true
                    contentDescription = group
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ToolbarIconButton(HejtoIcons.Undo, stringResource(R.string.ds_format_undo), enabled && canUndo, onUndo)
            ToolbarIconButton(HejtoIcons.Redo, stringResource(R.string.ds_format_redo), enabled && canRedo, onRedo)
            FormatAction.entries.forEach { action ->
                val on = action in active
                val label = action.label()
                val state = stringResource(if (on) R.string.ds_format_on else R.string.ds_format_off)
                IconToggleButton(
                    checked = on,
                    onCheckedChange = { onAction(action) },
                    enabled = enabled,
                    modifier = Modifier
                        .size(MinTouchTarget)
                        .semantics { stateDescription = state },
                    colors = IconButtonDefaults.iconToggleButtonColors(
                        checkedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                        checkedContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    ),
                ) {
                    Icon(imageVector = action.icon(), contentDescription = label, modifier = Modifier.size(22.dp))
                }
            }
        }
        if (notice != null) {
            Text(
                text = notice,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(horizontal = HejtoSpacing.l)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

@Composable
private fun ToolbarIconButton(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(MinTouchTarget)) {
        Icon(imageVector = icon, contentDescription = label, modifier = Modifier.size(22.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HejtoEditPreviewSwitch(previewing: Boolean, onPreviewingChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    SingleChoiceSegmentedButtonRow(modifier = modifier) {
        SegmentedButton(
            selected = !previewing,
            onClick = { onPreviewingChange(false) },
            modifier = Modifier.heightIn(min = MinTouchTarget),
            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
        ) { Text(stringResource(R.string.ds_format_edit)) }
        SegmentedButton(
            selected = previewing,
            onClick = { onPreviewingChange(true) },
            modifier = Modifier.heightIn(min = MinTouchTarget),
            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
        ) { Text(stringResource(R.string.ds_format_preview)) }
    }
}

@Composable
fun HejtoPreviewToggle(previewing: Boolean, onPreviewingChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.ds_format_preview)
    val state = stringResource(if (previewing) R.string.ds_format_on else R.string.ds_format_off)
    IconToggleButton(
        checked = previewing,
        onCheckedChange = onPreviewingChange,
        modifier = modifier.size(MinTouchTarget).semantics { stateDescription = state },
        colors = IconButtonDefaults.iconToggleButtonColors(
            checkedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
            checkedContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ),
    ) {
        Icon(imageVector = HejtoIcons.Visibility, contentDescription = label, modifier = Modifier.size(22.dp))
    }
}

@Composable
fun HejtoPreviewBox(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val label = stringResource(R.string.ds_format_preview)
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = 240.dp)
            .semantics { paneTitle = label },
    ) {
        Box(Modifier.verticalScroll(rememberScrollState()).padding(HejtoSpacing.m)) { content() }
    }
}

@Composable
fun HejtoLinkDialog(
    initialUrl: String,
    initialLabel: String,
    validate: (String) -> String?,
    onConfirm: (url: String, label: String) -> Unit,
    onDismiss: () -> Unit,
    onRemove: (() -> Unit)? = null,
) {
    val url = rememberTextFieldState(initialUrl)
    val label = rememberTextFieldState(initialLabel)
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ds_link_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
                OutlinedTextField(
                    state = url,
                    modifier = Modifier.fillMaxWidth().testTag("link_address"),
                    label = { Text(stringResource(R.string.ds_link_address)) },
                    isError = error != null,
                    supportingText = error?.let { message -> { Text(message, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive }) } },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Uri),
                    lineLimits = androidx.compose.foundation.text.input.TextFieldLineLimits.SingleLine,
                )
                OutlinedTextField(
                    state = label,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.ds_link_label)) },
                    lineLimits = androidx.compose.foundation.text.input.TextFieldLineLimits.SingleLine,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val problem = validate(url.text.toString())
                if (problem != null) error = problem else onConfirm(url.text.toString(), label.text.toString())
            }) { Text(stringResource(R.string.ds_link_confirm)) }
        },
        dismissButton = {
            Row {
                if (onRemove != null) TextButton(onClick = onRemove) { Text(stringResource(R.string.ds_link_remove)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.ds_link_cancel)) }
            }
        },
    )
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun HejtoFormatToolbarPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            Column(Modifier.padding(HejtoSpacing.l), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.m)) {
                HejtoFormatToolbar(active = emptySet(), onAction = {}, canUndo = false, canRedo = false, onUndo = {}, onRedo = {})
                HejtoFormatToolbar(active = setOf(FormatAction.Bold, FormatAction.Quote), onAction = {}, canUndo = true, canRedo = false, onUndo = {}, onRedo = {})
                HejtoEditPreviewSwitch(previewing = false, onPreviewingChange = {})
            }
        }
    }
}
