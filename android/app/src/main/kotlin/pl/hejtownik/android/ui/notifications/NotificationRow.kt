package pl.hejtownik.android.ui.notifications

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import pl.hejtownik.android.R
import pl.hejtownik.android.notifications.NotificationItem
import pl.hejtownik.android.notifications.NotificationKind
import pl.hejtownik.designsystem.component.Avatar
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.text.polishPluralString
import pl.hejtownik.designsystem.theme.HejtoElevation
import pl.hejtownik.designsystem.theme.HejtoNotificationMetrics
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtoTheme
import pl.hejtownik.designsystem.theme.MinTouchTarget
import pl.hejtownik.designsystem.theme.unreadRowTint

@Composable
fun NotificationRow(
    item: NotificationItem,
    onOpen: (NotificationItem) -> Unit,
    modifier: Modifier = Modifier,
    onMarkReadAction: (() -> Unit)? = null,
) {
    val unreadText = stringResource(R.string.notifications_unread)
    val target = item.target
    val open = stringResource(R.string.notifications_open_target)
    val markRead = stringResource(R.string.notifications_mark_read)
    val scheme = MaterialTheme.colorScheme
    val accent = HejtoTheme.accent

    val rowColor = if (item.unread) remember(scheme.background, accent.accent) { unreadRowTint(scheme.background, accent.accent) } else scheme.background
    val separator = scheme.outline.copy(alpha = 0.5f)
    val hairline = HejtoElevation.Card.hairline
    val meta = if (item.unread && item.groupCount > 1) {
        stringResource(
            R.string.notifications_meta_group,
            item.timeLabel,
            polishPluralString(item.groupCount, R.string.notifications_group_count_one, R.string.notifications_group_count_few, R.string.notifications_group_count_many),
        )
    } else {
        item.timeLabel
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(rowColor)

            .then(if (item.unread) Modifier.drawBehind { drawLine(separator, Offset(0f, size.height), Offset(size.width, size.height), strokeWidth = hairline.toPx()) } else Modifier)

            .then(if (target != null || item.unread) Modifier.clickable(onClickLabel = if (target != null) open else markRead, role = Role.Button) { onOpen(item) } else Modifier)
            .padding(horizontal = HejtoSpacing.screenMargin, vertical = HejtoSpacing.m)
            .heightIn(min = MinTouchTarget)
            .semantics(mergeDescendants = true) {
                if (item.unread) stateDescription = unreadText
                if (item.unread && onMarkReadAction != null) {
                    customActions = listOf(CustomAccessibilityAction(markRead) { onMarkReadAction(); true })
                }
            },
        horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.m),
        verticalAlignment = Alignment.Top,
    ) {
        NotificationAvatar(item = item, rowColor = rowColor)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (item.unread) FontWeight.Bold else FontWeight.Normal,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            item.excerpt?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = meta,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
        if (item.unread) {
            Box(
                Modifier
                    .padding(top = HejtoSpacing.s)
                    .size(HejtoNotificationMetrics.unreadDot)
                    .clip(CircleShape)
                    .background(scheme.primary),
            )
        }
    }
}

@Composable
private fun NotificationAvatar(item: NotificationItem, rowColor: Color) {
    val scheme = MaterialTheme.colorScheme
    val size = HejtoNotificationMetrics.avatar + HejtoNotificationMetrics.badgeOverhang
    val name = item.senderName
    Box(Modifier.size(size)) {
        if (name == null) {
            Box(
                Modifier.size(HejtoNotificationMetrics.avatar).clip(CircleShape).background(scheme.secondaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(item.kind.icon(), contentDescription = null, tint = scheme.onSecondaryContainer)
            }
        } else {
            Avatar(imageUrl = item.senderAvatarUrl, name = name, size = HejtoNotificationMetrics.avatar, decorative = true)
            KindBadge(kind = item.kind, rowColor = rowColor, modifier = Modifier.align(Alignment.BottomEnd))
        }
    }
}

@Composable
private fun KindBadge(kind: NotificationKind, rowColor: Color, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val accent = HejtoTheme.accent
    val fill = if (kind == NotificationKind.Like) accent.accent else scheme.primary
    val ink = if (kind == NotificationKind.Like) accent.onAccent else scheme.onPrimary
    Box(
        modifier.size(HejtoNotificationMetrics.kindBadge).clip(CircleShape).background(rowColor).padding(HejtoNotificationMetrics.badgeRing),
    ) {
        Box(Modifier.fillMaxSize().clip(CircleShape).background(fill), contentAlignment = Alignment.Center) {
            Icon(kind.icon(), contentDescription = null, tint = ink, modifier = Modifier.size(HejtoNotificationMetrics.kindBadgeIcon))
        }
    }
}

@Composable
internal fun NotificationKind.icon(): ImageVector = when (this) {
    NotificationKind.Comment -> HejtoIcons.Comment
    NotificationKind.Like -> HejtoIcons.Heart
    NotificationKind.Follow -> HejtoIcons.PersonAdd
    NotificationKind.Post -> HejtoIcons.Article
    NotificationKind.Mention -> HejtoIcons.AlternateEmail
    NotificationKind.Warning -> HejtoIcons.Error
    NotificationKind.Community -> HejtoIcons.People
    NotificationKind.Achievement -> HejtoIcons.Star
    NotificationKind.System, NotificationKind.Other -> HejtoIcons.Notifications
}

@Composable
fun SwipeableNotificationRow(
    item: NotificationItem,
    onOpen: (NotificationItem) -> Unit,
    onSwipeRead: (NotificationItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!item.unread) {
        NotificationRow(item = item, onOpen = onOpen, modifier = modifier)
        return
    }
    val latestItem by rememberUpdatedState(item)
    val latestSwipe by rememberUpdatedState(onSwipeRead)
    val state = rememberSwipeToDismissBoxState()

    LaunchedEffect(state.currentValue) {
        if (state.currentValue != SwipeToDismissBoxValue.Settled) {
            latestSwipe(latestItem)
            state.snapTo(SwipeToDismissBoxValue.Settled)
        }
    }
    SwipeToDismissBox(
        state = state,
        backgroundContent = { SwipeReadBackground(state) },
        modifier = modifier,
    ) {
        NotificationRow(item = item, onOpen = onOpen, onMarkReadAction = { onSwipeRead(item) })
    }
}

@Composable
private fun SwipeReadBackground(state: SwipeToDismissBoxState) {
    val direction = state.dismissDirection
    if (direction == SwipeToDismissBoxValue.Settled) {
        Box(Modifier.fillMaxSize())
        return
    }
    Box(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(horizontal = HejtoSpacing.screenMargin),
        contentAlignment = if (direction == SwipeToDismissBoxValue.StartToEnd) Alignment.CenterStart else Alignment.CenterEnd,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s), verticalAlignment = Alignment.CenterVertically) {
            Icon(HejtoIcons.DoneAll, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface)
            Text(
                text = stringResource(R.string.notifications_swipe_read),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}
