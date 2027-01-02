package pl.hejtownik.designsystem.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import pl.hejtownik.designsystem.R
import pl.hejtownik.designsystem.motion.LocalReducedMotion
import pl.hejtownik.designsystem.theme.HejtoElevation
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.hejtoLayer
import pl.hejtownik.designsystem.theme.HejtoTheme
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.MinTouchTarget

enum class HejtoStatTileState { Normal, Loading, Stale }

private const val PulseStrength = 0.3f

@Composable
private fun Modifier.pulseOnChange(key: Any?, color: Color): Modifier {
    val reduced = LocalReducedMotion.current
    val strength = remember { Animatable(0f) }
    var seen by remember { mutableStateOf(false) }
    LaunchedEffect(key) {
        if (!seen) {
            seen = true
            return@LaunchedEffect
        }
        val millis = pulseMillis(reduced)
        if (millis == 0) return@LaunchedEffect
        strength.snapTo(1f)
        strength.animateTo(0f, tween(durationMillis = millis, easing = LinearEasing))
    }
    return drawBehind {
        val s = strength.value
        if (s > 0f) drawRect(color.copy(alpha = PulseStrength * s))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HejtoStatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    baseline: HejtoDeltaBaseline? = null,
    delta: Int? = null,
    deltaTone: HejtoTone = HejtoTone.Neutral,
    series: List<Float?>? = null,
    state: HejtoStatTileState = HejtoStatTileState.Normal,
    staleNote: String? = null,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    secondBaseline: HejtoDeltaBaseline? = null,
    secondDelta: Int? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.medium
    val loading = state == HejtoStatTileState.Loading
    val stale = state == HejtoStatTileState.Stale
    val sentence = if (loading) {
        stringResource(R.string.ds_dv_tile_loading, label)
    } else {
        statTileSentence(
            head = stringResource(R.string.ds_dv_tile_sentence, label, value),
            delta = baseline?.let { first ->
                val head = hejtoDeltaSpoken(delta, first)
                if (secondBaseline == null) head else stringResource(R.string.ds_dv_tile_two_deltas, head, hejtoDeltaSpoken(secondDelta, secondBaseline))
            },
            staleNote = staleNote.takeIf { stale },
            chart = series?.let { hejtoSparklineDescription(it) },
        )
    }
    var m = modifier
        .fillMaxWidth()
        .hejtoLayer(HejtoElevation.Card, shape)
        .clip(shape)
        .pulseOnChange(value, HejtoTheme.accent.accent)
    if (onClick != null && !loading) m = m.clickable(onClickLabel = onClickLabel, role = Role.Button, onClick = onClick)
    Box(modifier = m.heightIn(min = MinTouchTarget).clearAndSetSemantics { contentDescription = sentence }) {
        if (loading) {
            TileSkeleton(withDelta = baseline != null, withChart = series != null)
        } else {
            Column(Modifier.padding(HejtoSpacing.m), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
                Text(text = label, style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant)
                Text(
                    text = value,
                    style = MaterialTheme.typography.headlineLarge,
                    color = if (stale) scheme.onSurfaceVariant else scheme.onSurface,
                    maxLines = 1,
                )
                if (baseline != null && secondBaseline != null) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
                        HejtoDeltaChip(delta, baseline, tone = deltaTone, stale = stale)
                        HejtoDeltaChip(secondDelta, secondBaseline, tone = deltaTone, stale = stale)
                    }
                } else if (baseline != null) {
                    HejtoDeltaChip(delta, baseline, tone = deltaTone, stale = stale)
                }
                if (series != null) HejtoSparkline(series, Modifier.fillMaxWidth(), tone = deltaTone, stale = stale)
                if (series != null && summarizeSparkline(series).isEmpty) {
                    Text(stringResource(R.string.ds_dv_tile_no_history), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                }
                if (stale && staleNote != null) {
                    Text(staleNote, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun TileSkeleton(withDelta: Boolean, withChart: Boolean) {
    val shimmer = rememberHejtoShimmer()
    val block = RoundedCornerShape(6.dp)
    Column(Modifier.padding(HejtoSpacing.m), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
        HejtoSkeletonBlock(Modifier.width(96.dp).height(14.dp), block, shimmer)
        HejtoSkeletonBlock(Modifier.width(64.dp).height(32.dp), block, shimmer)
        if (withDelta) HejtoSkeletonBlock(Modifier.width(120.dp).height(22.dp), RoundedCornerShape(percent = 50), shimmer)
        if (withChart) HejtoSkeletonBlock(Modifier.fillMaxWidth().height(SparklineHeight), block, shimmer)
    }
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun HejtoStatTilePreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(Modifier.padding(HejtoSpacing.l), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.m)) {
                HejtoStatTile("Oczekujące zgłoszenia", "14", baseline = HejtoDeltaBaseline.HourAgo, delta = 3, deltaTone = HejtoTone.Bad, series = HejtoDataVizSamples.Rising, onClick = {})
                HejtoStatTile("Nowe komentarze na godzinę", "212", baseline = HejtoDeltaBaseline.YesterdaySameTime, delta = -9, deltaTone = HejtoTone.Good, series = HejtoDataVizSamples.WithGaps)
                HejtoStatTile("Trafienia obserwatora", "0", baseline = HejtoDeltaBaseline.SinceOpen, delta = null, series = HejtoDataVizSamples.Empty)
            }
        }
    }
}
