package pl.hejtownik.android.ui.commandcenter

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import pl.hejtownik.android.R
import pl.hejtownik.android.commandcenter.NeedsYou
import pl.hejtownik.android.commandcenter.TileMode
import pl.hejtownik.android.commandcenter.TileView
import pl.hejtownik.android.commandcenter.widgetView
import pl.hejtownik.core.livewatch.LivePhase
import pl.hejtownik.core.livewatch.SourceStatus
import pl.hejtownik.core.livewatch.hot.HotSpot
import pl.hejtownik.core.livewatch.hot.HotSpotsSnapshot
import pl.hejtownik.core.livewatch.hot.SpotKind
import pl.hejtownik.core.livewatch.hot.SpotTrend
import pl.hejtownik.designsystem.text.polishPluralString
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.MinTouchTarget
import kotlin.time.Instant

private const val STALE_ALPHA = 0.6f

@Composable
internal fun HotSpotsWidget(
    spots: HotSpotsSnapshot,
    source: SourceStatus?,
    answered: Boolean,
    phase: LivePhase,
    now: Instant,
    links: CommandCenterLinks,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = source?.let { widgetView(answered, it, now, phase) } ?: TileView(if (answered) TileMode.Normal else TileMode.Loading, null, null)
    if (view.mode == TileMode.Hidden) return
    val title = stringResource(R.string.command_center_spots_title)
    WidgetCard(modifier) {
        Column {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            Text(
                stringResource(R.string.command_center_spots_subtitle),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        when (view.mode) {
            TileMode.Loading -> WidgetSkeleton(rows = 2, description = stringResource(R.string.command_center_spots_loading))
            TileMode.Error -> WidgetError(title, view, onRetry)
            TileMode.Hidden -> Unit
            TileMode.Normal, TileMode.Stale -> {
                val stale = view.mode == TileMode.Stale
                if (spots.spots.isEmpty()) {
                    Text(
                        stringResource(R.string.command_center_spots_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = HejtoSpacing.s),
                    )
                } else {
                    Column(Modifier.alpha(if (stale) STALE_ALPHA else 1f)) {
                        spots.spots.forEachIndexed { index, spot ->
                            if (index > 0) HorizontalDivider()
                            HotSpotRow(spot, onOpen = { if (spot.kind == SpotKind.Community) links.openCommunity(spot.name) else links.openTag(spot.name) })
                        }
                    }
                }
                if (!spots.baselineKnown) HotNote(stringResource(R.string.command_center_spots_no_baseline))
                HotNote(stringResource(R.string.command_center_spots_basis))
                if (stale) StaleNote(view.age)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HotSpotRow(spot: HotSpot, onOpen: () -> Unit) {
    val kind = stringResource(if (spot.kind == SpotKind.Community) R.string.command_center_spots_community else R.string.command_center_spots_tag)
    val posts = polishPluralString(spot.count, R.string.command_center_spots_posts_one, R.string.command_center_spots_posts_few, R.string.command_center_spots_posts_many)
    val trend = when (spot.trend) {
        SpotTrend.Up -> stringResource(R.string.command_center_spots_trend_up)
        SpotTrend.Down -> stringResource(R.string.command_center_spots_trend_down)
        SpotTrend.Same -> stringResource(R.string.command_center_spots_trend_same)
        SpotTrend.Unknown -> null
    }

    val name = isolated(spot.name)
    val accent = NeedsYou.spot(spot.kind.name, spot.name) in LocalNeedsYou.current
    val sentence = buildString {
        append(stringResource(R.string.command_center_spots_row_sentence, kind, name, posts))
        spot.expected?.let { append(" ").append(stringResource(R.string.command_center_spots_row_compare, it, trend.orEmpty())) }
        if (spot.hot) append(" ").append(stringResource(R.string.command_center_spots_row_hot))
        if (spot.reports > 0) append(" ").append(stringResource(R.string.command_center_spots_row_reports, spot.reports))
    }
    Column(
        Modifier.fillMaxWidth()
            .clickable(onClickLabel = stringResource(R.string.command_center_spots_row_open), role = Role.Button, onClick = onOpen)
            .heightIn(min = MinTouchTarget)
            .clearAndSetSemantics { contentDescription = sentence }
            .padding(vertical = HejtoSpacing.s),
        verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
            Text(name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            if (spot.hot) LabelChip(stringResource(R.string.command_center_spots_hot), if (accent) ChipTone.Bad else ChipTone.Notice)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.xs), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
            LabelChip(kind)
            Text(posts, style = MaterialTheme.typography.bodyMedium)
            spot.expected?.let { LabelChip(stringResource(R.string.command_center_spots_usual, it), if (spot.trend == SpotTrend.Up) ChipTone.Notice else ChipTone.Neutral) }
            if (spot.reports > 0) LabelChip(stringResource(R.string.command_center_spots_reports, spot.reports), if (accent) ChipTone.Bad else ChipTone.Neutral)
        }
    }
}
