package pl.hejtownik.android.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.launch
import pl.hejtownik.android.R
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
    content: @Composable () -> Unit,
) {
    val scope = rememberCoroutineScope()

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
                onSelect = { target ->
                    onSelect(target)
                    scope.launch { drawerState.close() }
                },
            )
        },
        content = content,
    )
}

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
) {
    val title = stringResource(R.string.drawer_title)
    ModalDrawerSheet(
        modifier = modifier.semantics { paneTitle = title },
        drawerContainerColor = HejtoSheetDefaults.containerColor,
        drawerTonalElevation = HejtoSheetDefaults.tonalElevation,
    ) {
        header()
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            for (section in drawerSectionsFor(moderator, gift, tinder)) {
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
    val unreadWords = when {
        badgeCount > BadgeCap -> stringResource(R.string.drawer_badge_unread_over, BadgeCap.toString())
        badgeCount > 0 -> stringResource(R.string.drawer_badge_unread, badgeCount.toString())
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
}
