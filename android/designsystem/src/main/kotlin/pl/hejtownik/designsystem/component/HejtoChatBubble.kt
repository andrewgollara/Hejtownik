package pl.hejtownik.designsystem.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.ZeroCornerSize
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import pl.hejtownik.designsystem.R
import pl.hejtownik.designsystem.theme.HejtoCardMetrics
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.MinTouchTarget

enum class ChatBubbleState { Sent, Sending, Failed }

@Immutable
class MessageAction(val label: String, val onClick: () -> Unit)

private const val EmptySideWeight = 0.15f

@Composable
fun HejtoChatBubble(
    mine: Boolean,
    modifier: Modifier = Modifier,
    author: String? = null,
    time: String? = null,
    state: ChatBubbleState = ChatBubbleState.Sent,
    failureText: String? = null,
    onRetry: (() -> Unit)? = null,
    actions: List<MessageAction> = emptyList(),
    content: @Composable ColumnScope.() -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme

    val base0 = if (mine) scheme.primaryContainer else scheme.surface
    val container = if (state == ChatBubbleState.Sending) base0.copy(alpha = SendingAlpha) else base0
    val ink = if (mine) scheme.onPrimaryContainer else scheme.onSurface
    val base = MaterialTheme.shapes.medium

    val shape = if (mine) base.copy(bottomEnd = ZeroCornerSize) else base.copy(bottomStart = ZeroCornerSize)
    val sending = stringResource(R.string.ds_message_sending)
    val failed = stringResource(R.string.ds_message_failed)

    val speaker = if (mine) stringResource(R.string.ds_message_mine) else stringResource(R.string.ds_message_theirs, author.orEmpty())
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = HejtoSpacing.screenMargin, vertical = HejtoSpacing.xs),
        horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
    ) {
        if (mine) Spacer(Modifier.weight(EmptySideWeight))
        Box(Modifier.weight(1f - EmptySideWeight, fill = false)) {
            Surface(
                shape = shape,
                color = container,
                contentColor = ink,
                border = if (mine) null else BorderStroke(HejtoCardMetrics.fieldBorder, scheme.outlineVariant),
                modifier = Modifier
                    .pointerInput(actions.isNotEmpty()) {
                        if (actions.isNotEmpty()) detectTapGestures(onLongPress = { menuOpen = true })
                    }
                    .semantics {
                        stateDescription = when (state) {
                            ChatBubbleState.Sending -> speaker + ", " + sending
                            ChatBubbleState.Failed -> speaker + ", " + failed
                            ChatBubbleState.Sent -> speaker
                        }
                        if (actions.isNotEmpty()) customActions = actions.map { action -> CustomAccessibilityAction(action.label) { action.onClick(); true } }
                    },
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = HejtoSpacing.m, vertical = HejtoSpacing.s),
                    verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs),
                ) {
                    content()
                    Meta(time = time, state = state, failureText = failureText, onRetry = onRetry, sending = sending, failed = failed, ink = ink)
                }
            }
            if (actions.isNotEmpty()) {
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    for (action in actions) {
                        DropdownMenuItem(text = { Text(action.label) }, onClick = { menuOpen = false; action.onClick() })
                    }
                }
            }
        }
        if (!mine) Spacer(Modifier.weight(EmptySideWeight))
    }
}

private const val SendingAlpha = 0.72f
private const val MetaAlpha = 0.8f

@Composable
private fun ColumnScope.Meta(
    time: String?,
    state: ChatBubbleState,
    failureText: String?,
    onRetry: (() -> Unit)?,
    sending: String,
    failed: String,
    ink: androidx.compose.ui.graphics.Color,
) {
    val label = when (state) {
        ChatBubbleState.Sent -> time
        ChatBubbleState.Sending -> sending
        ChatBubbleState.Failed -> null
    }
    if (state == ChatBubbleState.Failed) {
        Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = HejtoSpacing.s)) {
                Text(
                    text = if (failureText.isNullOrBlank()) failed else stringResource(R.string.ds_message_failed_with_reason, failureText),
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (onRetry != null) {
                    TextButton(onClick = onRetry, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.ds_message_retry)) }
                }
            }
        }
    } else if (label != null) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = ink.copy(alpha = MetaAlpha),
            modifier = Modifier.align(Alignment.End),
        )
    }
}

@Composable
fun HejtoChatDayLabel(text: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(vertical = HejtoSpacing.s), contentAlignment = Alignment.Center) {
        Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceContainerHighest) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = HejtoSpacing.m, vertical = HejtoSpacing.xs),
            )
        }
    }
}
