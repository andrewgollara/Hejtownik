package pl.hejtownik.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import pl.hejtownik.designsystem.R
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.theme.HejtoCardMetrics
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.MinTouchTarget

@Composable
internal fun HejtoToggleIconButton(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    checkedIcon: ImageVector,
    uncheckedIcon: ImageVector,
    actionWhenOff: String,
    actionWhenOn: String,
    stateWhenOff: String,
    stateWhenOn: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    disabledState: String? = null,
    haptics: Boolean = true,
) {
    val feedback = LocalHapticFeedback.current
    val action = if (checked) actionWhenOn else actionWhenOff
    val state = if (!enabled && disabledState != null) disabledState else if (checked) stateWhenOn else stateWhenOff
    val tint = when {
        !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = DisabledAlpha)
        checked -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        modifier = modifier
            .size(MinTouchTarget)
            .clip(CircleShape)
            .semantics {
                contentDescription = action
                stateDescription = state
            }
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = { nowChecked ->

                    if (haptics) feedback.performHapticFeedback(if (nowChecked) HapticFeedbackType.Confirm else HapticFeedbackType.ToggleOff)
                    onCheckedChange(nowChecked)
                },
            ),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = if (checked) checkedIcon else uncheckedIcon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(HejtoCardMetrics.icon),
        )
    }
}

private const val DisabledAlpha = 0.38f

@Composable
fun HejtoPostMoreMenu(
    favorited: Boolean,
    followed: Boolean,
    modifier: Modifier = Modifier,
    onFavoriteToggle: ((Boolean) -> Unit)? = null,
    onFollowToggle: ((Boolean) -> Unit)? = null,
    favoritesEnabled: Boolean = true,
    onReport: (() -> Unit)? = null,
    onModerate: (() -> Unit)? = null,
    onEdit: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    onOpenCommunity: (() -> Unit)? = null,
    onSummon: (() -> Unit)? = null,
    onHide: (() -> Unit)? = null,
    buttonLabel: String? = null,
) {
    val offersFavorite = onFavoriteToggle != null && favoritesEnabled
    val offersFollow = onFollowToggle != null
    if (!offersFavorite && !offersFollow && onReport == null && onModerate == null && onEdit == null && onDelete == null && onOpenCommunity == null && onSummon == null && onHide == null) return
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        IconButton(onClick = { expanded = true }, modifier = Modifier.size(MinTouchTarget)) {
            Icon(
                imageVector = HejtoIcons.More,
                contentDescription = buttonLabel ?: stringResource(R.string.ds_more_options),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            if (offersFavorite && onFavoriteToggle != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(if (favorited) R.string.ds_favorite_remove else R.string.ds_favorite_add)) },
                    leadingIcon = { Icon(if (favorited) HejtoIcons.Bookmark else HejtoIcons.BookmarkOutline, contentDescription = null) },
                    onClick = {
                        expanded = false
                        onFavoriteToggle(!favorited)
                    },
                )
            }
            if (offersFollow && onFollowToggle != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(if (followed) R.string.ds_follow_remove else R.string.ds_follow_add)) },
                    leadingIcon = { Icon(if (followed) HejtoIcons.Notifications else HejtoIcons.NotificationsOutline, contentDescription = null) },
                    onClick = {
                        expanded = false
                        onFollowToggle(!followed)
                    },
                )
            }
            if (onOpenCommunity != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.ds_open_community)) },
                    onClick = {
                        expanded = false
                        onOpenCommunity()
                    },
                )
            }
            if (onSummon != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.ds_summon)) },
                    onClick = {
                        expanded = false
                        onSummon()
                    },
                )
            }
            if (onEdit != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.ds_edit_post)) },
                    onClick = {
                        expanded = false
                        onEdit()
                    },
                )
            }
            if (onDelete != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.ds_delete_post), color = MaterialTheme.colorScheme.error) },
                    onClick = {
                        expanded = false
                        onDelete()
                    },
                )
            }
            if (onHide != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.ds_hide_post)) },
                    onClick = {
                        expanded = false
                        onHide()
                    },
                )
            }
            if (onReport != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.ds_report_post)) },
                    onClick = {
                        expanded = false
                        onReport()
                    },
                )
            }
            if (onModerate != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.ds_moderate_post)) },
                    onClick = {
                        expanded = false
                        onModerate()
                    },
                )
            }
        }
    }
}

@PreviewLightDark
@Composable
private fun HejtoPostMoreMenuPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            Row(Modifier.padding(HejtoSpacing.l), horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
                HejtoPostMoreMenu(favorited = false, followed = true, onFavoriteToggle = {}, onFollowToggle = {})
            }
        }
    }
}
