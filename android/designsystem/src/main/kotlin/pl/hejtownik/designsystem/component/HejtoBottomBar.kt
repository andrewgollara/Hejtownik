@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package pl.hejtownik.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationItemIconPosition
import androidx.compose.material3.NavigationItemColors
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.ShortNavigationBarItemDefaults
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.sp
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.theme.HejtoBarMetrics
import pl.hejtownik.designsystem.theme.HejtoElevation
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtoTheme
import pl.hejtownik.designsystem.theme.LocalHejtoLook
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.math.max
import kotlin.math.roundToInt

data class NavBarItem(
    val icon: ImageVector,
    val label: String,
    val badgeCount: Int = 0,
    val badgeDescription: String? = null,
)

fun navBarBadgeText(count: Int): String? = when {
    count <= 0 -> null
    count > 99 -> "99+"
    else -> count.toString()
}

object HejtoNavBarDefaults {

    val ContentBottomPadding: Dp = HejtoSpacing.l
}

fun sharedLabelSize(maxSp: Float, minSp: Float, stepSp: Float = 0.5f, fits: (Float) -> Boolean): Float {
    var size = maxSp
    while (size > minSp && !fits(size)) size -= stepSp
    return size.coerceAtLeast(minSp)
}

@Composable
fun HejtoBottomBar(
    items: List<NavBarItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onSearch: () -> Unit,
    onCompose: () -> Unit,
    searchDescription: String,
    composeDescription: String,
    state: BottomBarScrollState,
    modifier: Modifier = Modifier,
    onReselect: (Int) -> Unit = {},
) {
    val accent = HejtoTheme.accent
    val look = LocalHejtoLook.current
    val mirrored = look.mirrorBottomBar
    val compact = look.compactBars
    val itemColors = ShortNavigationBarItemDefaults.colors(
        selectedIconColor = accent.onAccent,
        selectedTextColorTopIconPosition = MaterialTheme.colorScheme.onSurface,
        selectedTextColorStartIconPosition = MaterialTheme.colorScheme.onSurface,
        selectedIndicatorColor = accent.accent,
        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
        disabledIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
        disabledTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Surface(
        color = HejtoElevation.Sticky.container(),
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = modifier
            .fillMaxWidth()
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                val full = placeable.height.toFloat()
                if (state.heightPx != full) state.heightPx = full
                val shown = (placeable.height - state.hiddenPx).roundToInt().coerceAtLeast(0)

                layout(placeable.width, shown) { placeable.place(0, 0) }
            },
    ) {
        Column(Modifier.windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            val tabs: @Composable (Modifier) -> Unit = { tabModifier ->
                BarTabs(items, selectedIndex, onSelect, onReselect, mirrored, itemColors, tabModifier)
            }
            val buttons: @Composable () -> Unit = {
                BarButtons(onSearch, onCompose, searchDescription, composeDescription, mirrored)
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = HejtoSpacing.s, vertical = if (compact) HejtoBarMetrics.compactBottomBarPadding else HejtoBarMetrics.bottomBarPadding),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.xs),
            ) {
                if (mirrored) {
                    buttons()
                    tabs(Modifier.weight(1f))
                } else {
                    tabs(Modifier.weight(1f))
                    buttons()
                }
            }
        }
    }
}

@Composable
private fun BarTabs(
    items: List<NavBarItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onReselect: (Int) -> Unit,
    mirrored: Boolean,
    itemColors: NavigationItemColors,
    modifier: Modifier = Modifier,
) {

    BoxWithConstraints(modifier.selectableGroup()) {
        val base = MaterialTheme.typography.labelMedium
        val measurer = rememberTextMeasurer()
        val density = LocalDensity.current
        val gaps = HejtoSpacing.xs * (items.size - 1)
        val labelRoom = with(density) { ((maxWidth - gaps) / items.size - HejtoBarMetrics.labelInset * 2).toPx() }

        val labelSp = remember(items.map { it.label }, labelRoom, base, density) {
            sharedLabelSize(base.fontSize.value, HejtoBarMetrics.LabelMinSp) { sp ->
                items.all { measurer.measure(it.label, base.copy(fontSize = sp.sp), softWrap = false, maxLines = 1).size.width <= labelRoom }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.xs), verticalAlignment = Alignment.CenterVertically) {
            val order = if (mirrored) items.indices.reversed() else items.indices.toList()
            order.forEach { index ->
                val item = items[index]
                val isSelected = index == selectedIndex
                val badgeText = navBarBadgeText(item.badgeCount)
                val spoken = if (badgeText != null && item.badgeDescription != null) "${item.label}, ${item.badgeDescription}" else item.label
                ShortNavigationBarItem(
                    selected = isSelected,
                    onClick = { if (isSelected) onReselect(index) else onSelect(index) },
                    icon = {
                        if (badgeText != null) {

                            BadgedBox(badge = { Badge(Modifier.clearAndSetSemantics {}) { Text(badgeText) } }) {
                                Icon(imageVector = item.icon, contentDescription = null)
                            }
                        } else {
                            Icon(imageVector = item.icon, contentDescription = null)
                        }
                    },
                    label = {
                        Text(
                            text = item.label,
                            style = base.copy(fontSize = labelSp.sp),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Clip,
                        )
                    },
                    modifier = Modifier.weight(1f).semantics { contentDescription = spoken },
                    iconPosition = NavigationItemIconPosition.Top,
                    colors = itemColors,
                )
            }
        }
    }
}

@Composable
private fun BarButtons(
    onSearch: () -> Unit,
    onCompose: () -> Unit,
    searchDescription: String,
    composeDescription: String,
    mirrored: Boolean,
) {
    val accent = HejtoTheme.accent
    val compose: @Composable () -> Unit = {
        val modifier = Modifier.semantics { contentDescription = composeDescription }
        val elevation = FloatingActionButtonDefaults.bottomAppBarFabElevation()

        if (LocalHejtoLook.current.compactBars) {
            SmallFloatingActionButton(onClick = onCompose, containerColor = accent.accent, contentColor = accent.onAccent, elevation = elevation, modifier = modifier) {
                Icon(HejtoIcons.Edit, contentDescription = null)
            }
        } else {
            FloatingActionButton(onClick = onCompose, containerColor = accent.accent, contentColor = accent.onAccent, elevation = elevation, modifier = modifier) {
                Icon(HejtoIcons.Edit, contentDescription = null)
            }
        }
    }
    val search: @Composable () -> Unit = {
        IconButton(onClick = onSearch) {
            Icon(HejtoIcons.Search, contentDescription = searchDescription)
        }
    }
    if (mirrored) {
        compose()
        search()
    } else {
        search()
        compose()
    }
}

@Composable
fun Modifier.clearOfBottomBar(): Modifier {
    val state = LocalBottomBarState.current ?: return this
    val inset = WindowInsets.navigationBars
    return layout { measurable, constraints ->
        val bottom = max(state.visiblePx.roundToInt(), inset.getBottom(this))
        val placeable = measurable.measure(constraints.offset(vertical = -bottom))
        layout(placeable.width, placeable.height + bottom) { placeable.place(0, 0) }
    }
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun HejtoBottomBarPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface(Modifier.fillMaxSize()) {
            var selected by remember { mutableIntStateOf(0) }
            val state = remember { BottomBarScrollState() }
            Box(Modifier.fillMaxSize()) {
                HejtoBottomBar(
                    items = listOf(
                        NavBarItem(HejtoIcons.Home, "Główna"),
                        NavBarItem(HejtoIcons.Notifications, "Powiadomienia", badgeCount = 128, badgeDescription = "128 nowych"),
                        NavBarItem(HejtoIcons.Person, "Profil"),
                    ),
                    selectedIndex = selected,
                    onSelect = { selected = it },
                    onSearch = {},
                    onCompose = {},
                    searchDescription = "Szukaj",
                    composeDescription = "Napisz wpis",
                    state = state,
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }
    }
}
