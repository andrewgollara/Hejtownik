package pl.hejtownik.designsystem.component

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import pl.hejtownik.designsystem.R
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.theme.HejtoCardMetrics
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.MinTouchTarget

private const val UnreadTint = 0.3f

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HejtoConversationRow(
    name: String,
    preview: String,
    timeLabel: String,
    unread: Boolean,
    muted: Boolean,
    avatarUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    actions: List<MessageAction> = emptyList(),
    onClickLabel: String? = null,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val unreadText = stringResource(R.string.ds_message_unread)
    val mutedText = stringResource(R.string.ds_conversation_muted)
    val actionsLabel = stringResource(R.string.ds_conversation_actions)
    val scheme = MaterialTheme.colorScheme
    val tint = if (unread) scheme.primaryContainer.copy(alpha = UnreadTint) else scheme.background
    val quiet = muted && !unread
    Box(modifier) {
      Row(Modifier.fillMaxWidth().background(tint), verticalAlignment = Alignment.Top) {
        Row(
            modifier = Modifier
                .weight(1f)
                .combinedClickable(
                    onClickLabel = onClickLabel,
                    role = Role.Button,
                    onLongClickLabel = if (actions.isNotEmpty()) actionsLabel else null,
                    onLongClick = if (actions.isNotEmpty()) ({ menuOpen = true }) else null,
                    onClick = onClick,
                )
                .padding(start = HejtoSpacing.screenMargin, end = if (actions.isNotEmpty()) HejtoSpacing.xs else HejtoSpacing.screenMargin, top = HejtoSpacing.m, bottom = HejtoSpacing.m)
                .heightIn(min = MinTouchTarget)
                .semantics(mergeDescendants = true) {
                    if (unread) stateDescription = unreadText else if (muted) stateDescription = mutedText
                    if (actions.isNotEmpty()) customActions = actions.map { action -> CustomAccessibilityAction(action.label) { action.onClick(); true } }
                },
            horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.m),
            verticalAlignment = Alignment.Top,
        ) {
            Avatar(imageUrl = avatarUrl, name = name, size = HejtoCardMetrics.avatar, decorative = true)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
                    Text(
                        text = name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = if (unread) FontWeight.Bold else FontWeight.Normal,
                        color = if (quiet) scheme.onSurfaceVariant else scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = timeLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
                    Text(
                        text = preview,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (unread) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (unread) scheme.onSurface else scheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (unread) Box(Modifier.size(HejtoSpacing.s + HejtoSpacing.xs).clip(CircleShape).background(scheme.primary))
                }
                if (muted) {
                    Text(text = mutedText, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                }
            }
        }

        if (actions.isNotEmpty()) {
            IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(MinTouchTarget)) {
                Icon(HejtoIcons.More, contentDescription = actionsLabel, tint = scheme.onSurfaceVariant)
            }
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
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun HejtoConversationRowPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            Column {
                HejtoConversationRow("anna_test", "Hej! Widziałaś nowy wpis o Kotlinie?", "5 min temu", unread = true, muted = false, avatarUrl = null, onClick = {})
                HejtoConversationRow("bartek_test", "Ty: Dzięki, odezwę się jutro", "wczoraj", unread = false, muted = false, avatarUrl = null, onClick = {})
                HejtoConversationRow("celina_test", "Brak treści", "3 dni temu", unread = false, muted = true, avatarUrl = null, onClick = {})
            }
        }
    }
}
