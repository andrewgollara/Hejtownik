package pl.hejtownik.android.ui.commandcenter

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import pl.hejtownik.android.R
import pl.hejtownik.android.commandcenter.NeedsYou
import pl.hejtownik.android.commandcenter.PulseState
import pl.hejtownik.android.commandcenter.PulseTile
import pl.hejtownik.android.commandcenter.TileMode
import pl.hejtownik.android.commandcenter.TileView
import pl.hejtownik.android.commandcenter.tileView
import pl.hejtownik.core.livewatch.LivePhase
import pl.hejtownik.designsystem.component.HejtoDeltaBaseline
import pl.hejtownik.designsystem.component.HejtoStatTile
import pl.hejtownik.designsystem.component.HejtoStatTileState
import pl.hejtownik.designsystem.component.HejtoTone
import pl.hejtownik.designsystem.component.rememberThrottledAnnouncement
import pl.hejtownik.designsystem.theme.HejtoElevation
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.MinTouchTarget
import pl.hejtownik.designsystem.theme.hejtoLayer
import kotlin.time.Instant

private const val OneColumnFromFontScale = 1.3f

@Composable
internal fun PulseStrip(
    pulse: PulseState,
    phase: LivePhase,
    now: Instant,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    oneColumn: Boolean = LocalDensity.current.fontScale >= OneColumnFromFontScale,
) {
    val pending = tileView(pulse.pending, now, phase)
    val posts = tileView(pulse.posts, now, phase)
    val comments = tileView(pulse.comments, now, phase)
    val watch = tileView(pulse.watch, now, phase)
    val small = buildList<@Composable (Modifier) -> Unit> {
        if (posts.mode != TileMode.Hidden) add { m -> PostsTile(pulse.posts, posts, onRetry, m) }
        if (comments.mode != TileMode.Hidden) add { m -> CommentsTile(pulse.comments, comments, onRetry, m) }
        if (watch.mode != TileMode.Hidden) add { m -> WatchTile(pulse.watch, watch, m) }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
        if (pending.mode != TileMode.Hidden) {
            PendingTile(pulse.pending, pending, onRetry, Modifier)
            if (pending.mode == TileMode.Normal && pulse.pending.value == 0) {
                Text(
                    text = stringResource(R.string.command_center_pending_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = HejtoSpacing.xs),
                )
            }
        }
        if (oneColumn) {
            small.forEach { tile -> tile(Modifier) }
        } else {
            small.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
                    pair.forEach { tile -> tile(Modifier.weight(1f)) }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        val unavailable = if (comments.mode == TileMode.Hidden) stringResource(R.string.command_center_comments_unavailable) else ""
        val announced = rememberThrottledAnnouncement(unavailable)
        if (unavailable.isNotEmpty()) {
            Text(
                text = unavailable,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = HejtoSpacing.xs).semantics {
                    liveRegion = LiveRegionMode.Polite
                    contentDescription = announced
                },
            )
        }
    }
}

@Composable
private fun PendingTile(tile: PulseTile, view: TileView, onRetry: () -> Unit, modifier: Modifier) {
    val hour = tile.deltaHour
    val primary = if (hour != null) HejtoDeltaBaseline.HourAgo to hour else HejtoDeltaBaseline.SinceOpen to tile.deltaSinceOpen
    val secondary = if (hour != null) HejtoDeltaBaseline.SinceOpen to tile.deltaSinceOpen else null
    val accent = NeedsYou.PENDING in LocalNeedsYou.current
    val tone = when {
        (primary.second ?: 0) > 0 -> if (accent) HejtoTone.Bad else HejtoTone.Neutral
        (primary.second ?: 0) < 0 -> HejtoTone.Good
        else -> HejtoTone.Neutral
    }
    TileOrError(
        label = stringResource(R.string.command_center_tile_pending),
        tile = tile,
        view = view,
        onRetry = onRetry,
        modifier = modifier,
        baseline = primary.first,
        delta = primary.second,
        tone = tone,
        secondBaseline = secondary?.first,
        secondDelta = secondary?.second,
    )
}

@Composable
private fun PostsTile(tile: PulseTile, view: TileView, onRetry: () -> Unit, modifier: Modifier) =
    TileOrError(stringResource(R.string.command_center_tile_posts), tile, view, onRetry, modifier, HejtoDeltaBaseline.HourAgo, tile.deltaHour, HejtoTone.Neutral)

@Composable
private fun CommentsTile(tile: PulseTile, view: TileView, onRetry: () -> Unit, modifier: Modifier) =
    TileOrError(stringResource(R.string.command_center_tile_comments), tile, view, onRetry, modifier, HejtoDeltaBaseline.HourAgo, tile.deltaHour, HejtoTone.Neutral)

@Composable
private fun WatchTile(tile: PulseTile, view: TileView, modifier: Modifier) =
    TileOrError(stringResource(R.string.command_center_tile_watch), tile, view, {}, modifier, null, null, HejtoTone.Neutral)

@Composable
private fun TileOrError(
    label: String,
    tile: PulseTile,
    view: TileView,
    onRetry: () -> Unit,
    modifier: Modifier,
    baseline: HejtoDeltaBaseline?,
    delta: Int?,
    tone: HejtoTone,
    secondBaseline: HejtoDeltaBaseline? = null,
    secondDelta: Int? = null,
) {
    if (view.mode == TileMode.Error) {
        ErrorTile(label, view, onRetry, modifier)
        return
    }
    val value = tile.value
    val shown = when {
        value == null -> ""
        tile.atLeast -> "$value+"
        else -> value.toString()
    }
    val spokenLabel = if (tile.atLeast) stringResource(R.string.command_center_at_least, label) else label
    HejtoStatTile(
        label = spokenLabel,
        value = shown,
        modifier = modifier,
        baseline = baseline,
        delta = delta,
        deltaTone = tone,
        series = tile.series,
        state = when (view.mode) {
            TileMode.Loading -> HejtoStatTileState.Loading
            TileMode.Stale -> HejtoStatTileState.Stale
            else -> HejtoStatTileState.Normal
        },
        staleNote = view.age?.let { stringResource(R.string.command_center_stale_note, ageShort(it)) },
        secondBaseline = secondBaseline,
        secondDelta = secondDelta,
    )
}

@Composable
private fun ErrorTile(label: String, view: TileView, onRetry: () -> Unit, modifier: Modifier) {
    val shape = MaterialTheme.shapes.medium
    val reason = stringResource(R.string.command_center_error_title, failureText(view.failure))
    val last = view.age?.let { stringResource(R.string.command_center_error_last, ageShort(it)) } ?: stringResource(R.string.command_center_error_never)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .hejtoLayer(HejtoElevation.Card, shape)
            .clip(shape)
            .padding(HejtoSpacing.m),
        verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs),
    ) {
        Column(
            modifier = Modifier.clearAndSetSemantics { contentDescription = "$label. $reason, $last" },
            verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs),
        ) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(reason, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            Text(last, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Button(onClick = onRetry, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.command_center_retry)) }
    }
}
