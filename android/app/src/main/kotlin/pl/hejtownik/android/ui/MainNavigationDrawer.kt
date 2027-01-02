package pl.hejtownik.android.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlinx.coroutines.launch
import pl.hejtownik.android.R
import pl.hejtownik.android.nav.DrawerBadge
import pl.hejtownik.android.nav.DrawerCounts
import pl.hejtownik.android.nav.DrawerEntry
import pl.hejtownik.android.nav.DrawerIcon
import pl.hejtownik.android.nav.DrawerTarget
import pl.hejtownik.android.nav.drawerPinnedSection
import pl.hejtownik.android.nav.drawerSectionsFor
import pl.hejtownik.designsystem.component.HejtoDrawerItem
import pl.hejtownik.designsystem.component.HejtoDrawerSectionTitle
import pl.hejtownik.designsystem.component.HejtoSheetDefaults
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.motion.LocalReducedMotion
import pl.hejtownik.designsystem.theme.HejtoSpacing

@Composable
fun MainNavigationDrawer(
    drawerState: DrawerState,
    selected: DrawerTarget?,
    counts: DrawerCounts,
    onSelect: (DrawerTarget) -> Unit,
    modifier: Modifier = Modifier,
    header: @Composable () -> Unit = { DrawerHeader() },
    moderator: Boolean = false,
    gift: Boolean = false,
    tinder: Boolean = false,
    hejtoStats: Boolean = false,
    edgeSwipe: Boolean = false,
    gestureInsets: WindowInsets = WindowInsets.systemGestures,
    content: @Composable () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val reducedMotion = LocalReducedMotion.current



    if (drawerState.targetValue == DrawerValue.Open) {
        BackHandler { scope.launch { drawerState.close() } }
    }
    ModalNavigationDrawer(
        modifier = modifier,
        drawerState = drawerState,
        gesturesEnabled = drawerState.currentValue == DrawerValue.Open,
        drawerContent = {
            MainDrawerSheet(
                selected = selected,
                counts = counts,
                header = header,
                moderator = moderator,
                gift = gift,
                tinder = tinder,
                hejtoStats = hejtoStats,
                onSelect = { target ->
                    onSelect(target)
                    scope.launch { drawerState.close() }
                },
            )
        },
        content = {
            Box(
                Modifier.fillMaxSize().edgeSwipeToOpen(
                    enabled = edgeSwipe,
                    insets = gestureInsets,
                    canOpen = { drawerState.targetValue == DrawerValue.Closed },
                    onOpen = { scope.launch { drawerState.openSmoothly(reducedMotion) } },
                ),
            ) { content() }
        },
    )
}


@Suppress("DEPRECATION")
internal suspend fun DrawerState.openSmoothly(reducedMotion: Boolean) {
    if (reducedMotion) snapTo(DrawerValue.Open) else animateTo(DrawerValue.Open, spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow))
}

internal val EdgeSwipeWidth = 24.dp

internal fun stripRange(systemZone: Float, strip: Float, windowWidth: Float, rtl: Boolean): ClosedFloatingPointRange<Float> =
    if (rtl) (windowWidth - systemZone - strip)..(windowWidth - systemZone) else systemZone..(systemZone + strip)

@Composable
private fun Modifier.edgeSwipeToOpen(enabled: Boolean, insets: WindowInsets, canOpen: () -> Boolean, onOpen: () -> Unit): Modifier {
    if (!enabled) return this
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val rtl = layoutDirection == LayoutDirection.Rtl
    val systemZone = (if (rtl) insets.getRight(density, layoutDirection) else insets.getLeft(density, layoutDirection)).toFloat()
    val strip = with(density) { EdgeSwipeWidth.toPx() }
    val windowWidth = LocalWindowInfo.current.containerSize.width.toFloat()
    val range = stripRange(systemZone, strip, windowWidth, rtl)
    var windowLeft by remember { mutableFloatStateOf(0f) }
    val latestOnOpen by rememberUpdatedState(onOpen)
    val latestCanOpen by rememberUpdatedState(canOpen)
    return onGloballyPositioned { windowLeft = it.positionInWindow().x }.pointerInput(range, rtl) {
        val trigger = viewConfiguration.touchSlop * TRIGGER_OF_SLOP
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (down.position.x + windowLeft !in range || !latestCanOpen()) return@awaitEachGesture
            val inward = if (rtl) -1f else 1f
            var along = 0f
            var across = 0f
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                if (!change.pressed || change.isConsumed) return@awaitEachGesture
                along += (change.position.x - change.previousPosition.x) * inward
                across += change.position.y - change.previousPosition.y
                if (abs(across) > trigger && abs(across) > abs(along)) return@awaitEachGesture
                if (along >= trigger) {
                    change.consume()
                    break
                }
            }
            latestOnOpen()
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                change.consume()
                if (!change.pressed) return@awaitEachGesture
            }
        }
    }
}

private const val TRIGGER_OF_SLOP = 0.9f

@Composable
internal fun MainDrawerSheet(
    selected: DrawerTarget?,
    counts: DrawerCounts,
    onSelect: (DrawerTarget) -> Unit,
    modifier: Modifier = Modifier,
    header: @Composable () -> Unit = { DrawerHeader() },
    moderator: Boolean = false,
    gift: Boolean = false,
    tinder: Boolean = false,
    hejtoStats: Boolean = false,
) {
    val title = stringResource(R.string.drawer_title)
    ModalDrawerSheet(
        modifier = modifier.semantics { paneTitle = title },
        drawerContainerColor = HejtoSheetDefaults.containerColor,
        drawerTonalElevation = HejtoSheetDefaults.tonalElevation,
    ) {
        header()
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            for (section in drawerSectionsFor(moderator, gift, tinder, hejtoStats)) {
                HejtoDrawerSectionTitle(stringResource(section.title))
                for (entry in section.entries) {
                    DrawerRow(entry, selected, counts, onSelect)
                }
            }
        }
        HorizontalDivider(Modifier.padding(horizontal = HejtoSpacing.xl, vertical = HejtoSpacing.xs), color = MaterialTheme.colorScheme.outlineVariant)
        HejtoDrawerSectionTitle(stringResource(drawerPinnedSection.title))
        for (entry in drawerPinnedSection.entries) {
            DrawerRow(entry, selected, counts, onSelect)
        }
        Spacer(Modifier.height(HejtoSpacing.s))
    }
}

private const val BadgeCap = 99

@Composable
private fun DrawerRow(entry: DrawerEntry, selected: DrawerTarget?, counts: DrawerCounts, onSelect: (DrawerTarget) -> Unit) {
    val badgeCount = entry.badge?.let(counts::of) ?: 0
    val pending = entry.badge == DrawerBadge.Pending
    val unreadWords = when {
        badgeCount > BadgeCap -> stringResource(if (pending) R.string.drawer_badge_pending_over else R.string.drawer_badge_unread_over, BadgeCap.toString())
        badgeCount > 0 -> stringResource(if (pending) R.string.drawer_badge_pending else R.string.drawer_badge_unread, badgeCount.toString())
        else -> null
    }
    val badgeText = when {
        badgeCount > BadgeCap -> stringResource(R.string.drawer_badge_over, BadgeCap.toString())
        badgeCount > 0 -> badgeCount.toString()
        else -> null
    }
    HejtoDrawerItem(
        label = stringResource(entry.label),
        icon = entry.icon.vector(),
        selected = selected == entry.target,
        onClick = { onSelect(entry.target) },
        badgeText = badgeText,
        badgeDescription = unreadWords,
    )
}

@Composable
private fun DrawerIcon.vector(): ImageVector = when (this) {
    DrawerIcon.Person -> HejtoIcons.Person
    DrawerIcon.Messages -> HejtoIcons.Mail
    DrawerIcon.Notifications -> HejtoIcons.Notifications
    DrawerIcon.Saved -> HejtoIcons.Bookmark
    DrawerIcon.Followed -> HejtoIcons.People
    DrawerIcon.Search -> HejtoIcons.Search
    DrawerIcon.Link -> HejtoIcons.Link
    DrawerIcon.Settings -> HejtoIcons.Settings
    DrawerIcon.Video -> HejtoIcons.Play
    DrawerIcon.Info -> HejtoIcons.Info
    DrawerIcon.Users -> HejtoIcons.Groups
    DrawerIcon.Communities -> HejtoIcons.Forum
    DrawerIcon.Reports -> HejtoIcons.Info
    DrawerIcon.Gift -> HejtoIcons.Info
    DrawerIcon.Tinder -> HejtoIcons.Star
    DrawerIcon.Quests -> HejtoIcons.Flame
    DrawerIcon.Stats -> HejtoIcons.BarChart
    DrawerIcon.Dashboard -> HejtoIcons.BarChart
    DrawerIcon.Drafts -> HejtoIcons.Edit
}
