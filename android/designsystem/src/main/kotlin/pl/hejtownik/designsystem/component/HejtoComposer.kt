package pl.hejtownik.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import pl.hejtownik.designsystem.R
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.text.CharacterBudget
import pl.hejtownik.designsystem.theme.HejtoCardMetrics
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.MinTouchTarget

private const val MaxFieldLines = 6

@Composable
fun HejtoCommentField(
    textState: TextFieldState,
    onSend: () -> Unit,
    canSend: Boolean,
    sending: Boolean,
    modifier: Modifier = Modifier,
    hint: String = stringResource(R.string.ds_composer_hint),
    sendLabel: String = stringResource(R.string.ds_composer_send),
    sendingDescription: String = stringResource(R.string.ds_composer_sending),
    replyTo: String? = null,
    onClearReply: () -> Unit = {},

    editing: Boolean = false,
    budget: CharacterBudget? = null,
    focusRequester: FocusRequester = remember { FocusRequester() },

    toolbar: (@Composable () -> Unit)? = null,

    preview: (@Composable () -> Unit)? = null,
    previewing: Boolean = false,
    onPreviewingChange: (Boolean) -> Unit = {},

    fieldModifier: Modifier = Modifier,
    inputTransformation: InputTransformation? = null,
) {
    var focused by remember { mutableStateOf(false) }
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
        if (editing) {
            ReplyChip(text = stringResource(R.string.ds_composer_editing), clearDescription = stringResource(R.string.ds_composer_clear_edit), onClear = onClearReply)
        } else if (replyTo != null) {
            ReplyChip(text = stringResource(R.string.ds_composer_replying_to, replyTo), clearDescription = stringResource(R.string.ds_composer_clear_reply), onClear = onClearReply)
        }
        val hasEditor = toolbar != null && preview != null
        if (hasEditor && (focused || previewing || textState.text.isNotEmpty())) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f)) { if (!previewing) toolbar?.invoke() }
                HejtoPreviewToggle(previewing = previewing, onPreviewingChange = onPreviewingChange)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s),
            verticalAlignment = Alignment.Bottom,
        ) {
            if (previewing && preview != null) {
                HejtoPreviewBox(modifier = Modifier.weight(1f)) { preview() }
            } else {
                OutlinedTextField(
                    state = textState,
                    inputTransformation = inputTransformation,
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(focusRequester)
                        .onFocusChanged { focused = it.isFocused }
                        .then(fieldModifier),
                    readOnly = sending,
                    placeholder = { Text(hint) },
                    shape = MaterialTheme.shapes.extraLarge,
                    lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 1, maxHeightInLines = MaxFieldLines),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
            }
            HejtoProgressButton(
                text = sendLabel,
                onClick = onSend,
                loading = sending,
                enabled = canSend,
                loadingDescription = sendingDescription,
                modifier = Modifier.padding(bottom = HejtoSpacing.xs),
            )
        }
        if (budget != null && budget.showsCounter) HejtoCharacterCounter(budget)
    }
}

@Composable
fun HejtoCharacterCounter(budget: CharacterBudget, modifier: Modifier = Modifier) {
    val text = stringResource(
        if (budget.isOver) R.string.ds_composer_counter_over else R.string.ds_composer_counter,
        budget.length.toString(),
        budget.max.toString(),
    )
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = if (budget.isOver) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.fillMaxWidth().padding(horizontal = HejtoSpacing.l),
    )
}

@Composable
private fun ReplyChip(text: String, clearDescription: String, onClear: () -> Unit) {
    Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.secondaryContainer) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false).padding(start = HejtoSpacing.m),
            )
            IconButton(onClick = onClear, modifier = Modifier.size(MinTouchTarget)) {
                Icon(
                    imageVector = HejtoIcons.Close,
                    contentDescription = clearDescription,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(HejtoCardMetrics.icon),
                )
            }
        }
    }
}

@Composable
fun HejtoCommentPrompt(
    text: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    val shape = MaterialTheme.shapes.extraLarge

    val isButton = onClick != null
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (isButton) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceContainerHighest)
            .then(if (isButton) Modifier.border(HejtoCardMetrics.fieldBorder, MaterialTheme.colorScheme.outline, shape) else Modifier)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .heightIn(min = HejtoCardMetrics.commentFieldHeight)
            .padding(horizontal = HejtoSpacing.l, vertical = HejtoSpacing.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.m),
    ) {
        if (isButton) {
            Icon(
                imageVector = HejtoIcons.Edit,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(HejtoCardMetrics.icon),
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun HejtoCommentFieldPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            Column(Modifier.padding(HejtoSpacing.l), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.l)) {
                HejtoCommentField(textState = rememberTextFieldState(), onSend = {}, canSend = false, sending = false)
                HejtoCommentField(
                    textState = rememberTextFieldState("Zgadzam się, ale jest jedno „ale” — przy tak długim zdaniu pole rośnie w górę, aż do sześciu wierszy."),
                    onSend = {},
                    canSend = true,
                    sending = false,
                    replyTo = "jan_kowalski",
                )
                HejtoCommentField(textState = rememberTextFieldState("Wysyłam…"), onSend = {}, canSend = true, sending = true)
                HejtoCommentField(
                    textState = rememberTextFieldState("a".repeat(30)),
                    onSend = {},
                    canSend = false,
                    sending = false,
                    budget = CharacterBudget.of("a".repeat(4_020), max = 4_000),
                )
                HejtoCommentPrompt(text = "Zaloguj się, aby komentować", onClick = {})
                HejtoCommentPrompt(text = "Komentarze są wyłączone dla tego wpisu")
            }
        }
    }
}
