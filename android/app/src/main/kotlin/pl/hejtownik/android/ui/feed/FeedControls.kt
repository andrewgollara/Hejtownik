@file:OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)

package pl.hejtownik.android.ui.feed

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.Constraints
import pl.hejtownik.android.R
import pl.hejtownik.android.feed.FeedTypeFilter
import pl.hejtownik.android.feed.FeedView
import pl.hejtownik.android.community.CommunityPick
import pl.hejtownik.android.feed.activeFilterCount
import pl.hejtownik.designsystem.component.HejtoRemovableChip
import pl.hejtownik.android.feed.feedViewMenuGroups
import pl.hejtownik.core.repo.FeedSort
import pl.hejtownik.core.repo.Period
import pl.hejtownik.designsystem.component.HejtoFilterButton
import pl.hejtownik.designsystem.component.HejtoFilterGroup
import pl.hejtownik.designsystem.component.HejtoRemovableTagChip
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.motion.LocalReducedMotion
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.MinTouchTarget
import kotlin.math.roundToInt

internal val SortOptions: List<FeedSort> =
    listOf(FeedSort.Hot, FeedSort.Newest, FeedSort.MostLiked, FeedSort.MostCommented)

internal val PeriodOptions: List<Period> =
    listOf(Period.Hours3, Period.Hours6, Period.Hours12, Period.Hours24, Period.Week, Period.Month, Period.All)

private val SortLabels = mapOf(
    FeedSort.Hot to R.string.feed_sort_hot,
    FeedSort.Newest to R.string.feed_sort_newest,
    FeedSort.MostLiked to R.string.feed_sort_top,
    FeedSort.MostCommented to R.string.feed_sort_commented,
)

internal val ViewLabels = mapOf(
    FeedView.Homepage to R.string.feed_view_homepage,
    FeedView.Hot to R.string.feed_view_hot,
    FeedView.Top to R.string.feed_view_top,
    FeedView.Commented to R.string.feed_view_commented,
    FeedView.New to R.string.feed_view_new,
    FeedView.Followed to R.string.feed_view_followed,
    FeedView.Saved to R.string.feed_view_saved,
    FeedView.Random to R.string.feed_view_random,
)

private val PeriodLabels = mapOf(
    Period.Hours3 to R.string.feed_period_3h,
    Period.Hours6 to R.string.feed_period_6h,
    Period.Hours12 to R.string.feed_period_12h,
    Period.Hours24 to R.string.feed_period_day,
    Period.Week to R.string.feed_period_week,
    Period.Month to R.string.feed_period_month,
    Period.All to R.string.feed_period_all,
)

internal val TypeFilterLabels = mapOf(
    FeedTypeFilter.All to R.string.feed_type_all,
    FeedTypeFilter.Discussion to R.string.feed_type_discussion,
    FeedTypeFilter.Link to R.string.feed_type_link,
    FeedTypeFilter.Offer to R.string.feed_type_offer,
    FeedTypeFilter.Article to R.string.feed_type_article,
)

private val SideMargin = HejtoSpacing.screenMargin

private class LastPeriods {
    var value: List<Period> = emptyList()
}

private fun rowEnter(reduced: Boolean): EnterTransition = if (reduced) EnterTransition.None else fadeIn() + expandVertically()

private fun rowExit(reduced: Boolean): ExitTransition = if (reduced) ExitTransition.None else fadeOut() + shrinkVertically()

@Composable
fun PeriodRow(
    periods: List<Period>,
    period: Period?,
    onPeriodChange: (Period) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = SideMargin),
) {
    HejtoFilterGroup(
        options = periods.map { stringResource(PeriodLabels.getValue(it)) },
        selectedIndex = periods.indexOf(period),
        onSelect = { onPeriodChange(periods[it]) },
        modifier = modifier,
        groupLabel = stringResource(R.string.feed_period_label),
        contentPadding = contentPadding,
        quiet = true,
    )
}

@Composable
fun SortAndPeriodControls(
    sort: FeedSort,
    period: Period,
    showsPeriod: Boolean,
    onSortChange: (FeedSort) -> Unit,
    onPeriodChange: (Period) -> Unit,
    modifier: Modifier = Modifier,
) {
    val reduced = LocalReducedMotion.current
    Column(modifier) {
        HejtoFilterGroup(
            options = SortOptions.map { stringResource(SortLabels.getValue(it)) },
            selectedIndex = SortOptions.indexOf(sort),
            onSelect = { onSortChange(SortOptions[it]) },
            groupLabel = stringResource(R.string.feed_sort_label),
            contentPadding = PaddingValues(horizontal = SideMargin),
        )
        AnimatedVisibility(visible = showsPeriod, enter = rowEnter(reduced), exit = rowExit(reduced)) {
            PeriodRow(periods = PeriodOptions, period = period, onPeriodChange = onPeriodChange)
        }
    }
}

@Composable
fun FeedControlBar(
    view: FeedView,
    period: Period?,
    tags: List<String>,
    typeFilter: FeedTypeFilter,
    community: CommunityPick?,
    onPeriodChange: (Period) -> Unit,
    onOpenFilters: () -> Unit,
    onRemoveTag: (String) -> Unit,
    onRemoveCommunity: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val reduced = LocalReducedMotion.current

    val lastPeriods = remember { LastPeriods() }
    val periodOptions = view.periods.ifEmpty { lastPeriods.value }
    SideEffect { if (view.periods.isNotEmpty()) lastPeriods.value = view.periods }

    val count = activeFilterCount(tags, typeFilter, community)
    val button = stringResource(R.string.feed_filters_button)
    val description = if (count > 0) stringResource(R.string.feed_filters_button_active, count.toString()) else button

    Column(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            HejtoFilterButton(
                label = button,
                count = count,
                description = description,
                onClick = onOpenFilters,
                modifier = Modifier.padding(start = SideMargin),
            )
            AnimatedVisibility(
                visible = view.periods.isNotEmpty(),
                modifier = Modifier.weight(1f),
                enter = if (reduced) EnterTransition.None else fadeIn() + expandHorizontally(),
                exit = if (reduced) ExitTransition.None else fadeOut() + shrinkHorizontally(),
            ) {
                PeriodRow(
                    periods = periodOptions,
                    period = period,
                    onPeriodChange = onPeriodChange,
                    contentPadding = PaddingValues(start = HejtoSpacing.s, end = SideMargin),
                )
            }
        }
        AnimatedVisibility(visible = tags.isNotEmpty() || community != null, enter = rowEnter(reduced), exit = rowExit(reduced)) {
            FlowRow(
                modifier = Modifier.padding(start = SideMargin, end = SideMargin, bottom = HejtoSpacing.xs),
                horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.chipGap),
                verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs),
            ) {
                if (community != null) {
                    HejtoRemovableChip(
                        label = community.name,
                        description = stringResource(R.string.filters_community_remove, community.name),
                        onRemove = onRemoveCommunity,
                    )
                }
                for (tag in tags) {
                    HejtoRemovableTagChip(tag = tag, onRemove = { onRemoveTag(tag) })
                }
            }
        }
    }
}

@Composable
fun FeedViewTitle(
    view: FeedView,
    onSelect: (FeedView) -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    val name = stringResource(ViewLabels.getValue(view))
    val description = stringResource(R.string.feed_view_title_description, name)
    val changeLabel = stringResource(R.string.feed_view_change)
    val expandedWord = stringResource(if (open) R.string.feed_view_expanded else R.string.feed_view_collapsed)
    val selectedWord = stringResource(R.string.feed_view_selected)
    Box(modifier) {
        Row(
            modifier = Modifier
                .heightIn(min = MinTouchTarget)
                .clip(CircleShape)
                .clickable(onClickLabel = changeLabel, role = Role.DropdownList) { open = true }
                .semantics {

                    heading()
                    contentDescription = description
                    stateDescription = expandedWord
                }
                .padding(horizontal = HejtoSpacing.s),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.xs),
        ) {
            Text(text = name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            Icon(imageVector = HejtoIcons.ExpandMore, contentDescription = null)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            feedViewMenuGroups.forEachIndexed { group, views ->
                if (group > 0) HorizontalDivider()
                for (entry in views) {
                    val current = entry == view
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = stringResource(ViewLabels.getValue(entry)),
                                fontWeight = if (current) FontWeight.Bold else null,
                            )
                        },
                        leadingIcon = {
                            if (current) {
                                Icon(imageVector = HejtoIcons.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            } else {
                                Spacer(Modifier.size(HejtoSpacing.xl))
                            }
                        },
                        onClick = {
                            open = false
                            onSelect(entry)
                        },

                        modifier = Modifier.semantics {
                            role = Role.RadioButton
                            selected = current
                            if (current) stateDescription = selectedWord
                        },
                    )
                }
            }
        }
    }
}

@Composable
fun rememberControlsCollapse(): TopAppBarScrollBehavior {
    val reduced = LocalReducedMotion.current
    val state = rememberTopAppBarState()
    return if (reduced) {
        TopAppBarDefaults.enterAlwaysScrollBehavior(state = state, snapAnimationSpec = snap(), flingAnimationSpec = null)
    } else {
        TopAppBarDefaults.enterAlwaysScrollBehavior(state = state)
    }
}

fun TopAppBarScrollBehavior.show() {
    state.heightOffset = 0f
}

fun Modifier.collapsingControls(behavior: TopAppBarScrollBehavior): Modifier = this
    .layout { measurable, constraints ->
        val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
        val full = placeable.height
        if (behavior.state.heightOffsetLimit != -full.toFloat()) behavior.state.heightOffsetLimit = -full.toFloat()
        val offset = behavior.state.heightOffset.roundToInt().coerceIn(-full, 0)
        val shown = full + offset
        layout(placeable.width, shown) {
            placeable.placeRelativeWithLayer(0, offset) { alpha = if (full > 0) shown.toFloat() / full else 1f }
        }
    }
    .clipToBounds()

@PreviewLightDark
@PreviewFontScale
@Composable
private fun FeedControlBarPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            Column(verticalArrangement = Arrangement.spacedBy(HejtoSpacing.l)) {
                FeedControlBar(
                    view = FeedView.Homepage,
                    period = null,
                    tags = emptyList(),
                    typeFilter = FeedTypeFilter.All,
                    community = null,
                    onPeriodChange = {},
                    onOpenFilters = {},
                    onRemoveTag = {},
                    onRemoveCommunity = {},
                )
                FeedControlBar(
                    view = FeedView.Hot,
                    period = Period.Hours6,
                    tags = listOf("kotlin", "android", "polityka"),
                    typeFilter = FeedTypeFilter.Link,
                    community = CommunityPick("memy", "Memy"),
                    onPeriodChange = {},
                    onOpenFilters = {},
                    onRemoveTag = {},
                    onRemoveCommunity = {},
                )
            }
        }
    }
}
