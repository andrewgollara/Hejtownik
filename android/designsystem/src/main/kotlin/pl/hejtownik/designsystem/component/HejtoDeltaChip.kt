package pl.hejtownik.designsystem.component

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import pl.hejtownik.designsystem.R
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtownikTheme

enum class HejtoDeltaBaseline(@StringRes val chipLabel: Int, @StringRes val reference: Int) {
    SinceOpen(R.string.ds_dv_baseline_open_chip, R.string.ds_dv_baseline_open_ref),
    HourAgo(R.string.ds_dv_baseline_hour_chip, R.string.ds_dv_baseline_hour_ref),
    YesterdaySameTime(R.string.ds_dv_baseline_yesterday_chip, R.string.ds_dv_baseline_yesterday_ref),
    WeekAgo(R.string.ds_dv_baseline_week_chip, R.string.ds_dv_baseline_week_ref),
    MonthAgo(R.string.ds_dv_baseline_month_chip, R.string.ds_dv_baseline_month_ref),
}

internal enum class DeltaDirection { Up, Down, Flat, None }

internal fun deltaDirection(delta: Int?): DeltaDirection = when {
    delta == null -> DeltaDirection.None
    delta > 0 -> DeltaDirection.Up
    delta < 0 -> DeltaDirection.Down
    else -> DeltaDirection.Flat
}

@Composable
internal fun deltaWords(delta: Int?): String = when (deltaDirection(delta)) {
    DeltaDirection.Up -> stringResource(R.string.ds_dv_delta_up, "+$delta")
    DeltaDirection.Down -> stringResource(R.string.ds_dv_delta_down, "\u2212${abs(delta!!)}")
    DeltaDirection.Flat -> stringResource(R.string.ds_dv_delta_flat)
    DeltaDirection.None -> stringResource(R.string.ds_dv_delta_none)
}

@Composable
fun hejtoDeltaSpoken(delta: Int?, baseline: HejtoDeltaBaseline): String {
    val reference = stringResource(baseline.reference)
    return when (deltaDirection(delta)) {
        DeltaDirection.Up -> stringResource(R.string.ds_dv_delta_spoken_up, delta.toString(), reference)
        DeltaDirection.Down -> stringResource(R.string.ds_dv_delta_spoken_down, abs(delta!!).toString(), reference)
        DeltaDirection.Flat -> stringResource(R.string.ds_dv_delta_spoken_flat, reference)
        DeltaDirection.None -> stringResource(R.string.ds_dv_delta_none)
    }
}

@Composable
fun HejtoDeltaChip(
    delta: Int?,
    baseline: HejtoDeltaBaseline,
    modifier: Modifier = Modifier,
    tone: HejtoTone = HejtoTone.Neutral,
    stale: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val colors = toneColors(if (stale) HejtoTone.Neutral else tone, scheme)
    val spoken = hejtoDeltaSpoken(delta, baseline)
    val direction = deltaDirection(delta)
    Column(
        modifier = modifier.clearAndSetSemantics { contentDescription = spoken },
        verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs),
    ) {
        Surface(color = colors.container, contentColor = colors.onContainer, shape = RoundedCornerShape(percent = 50)) {
            Row(
                modifier = Modifier.padding(horizontal = HejtoSpacing.s, vertical = HejtoSpacing.xs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.xs),
            ) {
                if (direction != DeltaDirection.None) DeltaGlyph(direction, colors.onContainer)
                Text(text = deltaWords(delta), style = MaterialTheme.typography.labelLarge)
            }
        }
        if (direction != DeltaDirection.None) {
            Text(
                text = stringResource(baseline.chipLabel),
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DeltaGlyph(direction: DeltaDirection, color: Color) {
    Canvas(Modifier.size(10.dp)) { drawDeltaGlyph(direction, color) }
}

private fun DrawScope.drawDeltaGlyph(direction: DeltaDirection, color: Color) {
    val w = size.width
    val h = size.height
    when (direction) {
        DeltaDirection.Up -> drawPath(Path().apply { moveTo(w / 2, 0f); lineTo(w, h); lineTo(0f, h); close() }, color)
        DeltaDirection.Down -> drawPath(Path().apply { moveTo(0f, 0f); lineTo(w, 0f); lineTo(w / 2, h); close() }, color)
        DeltaDirection.Flat -> drawRect(color, topLeft = Offset(0f, h * 0.38f), size = Size(w, h * 0.24f))
        DeltaDirection.None -> Unit
    }
}

@PreviewLightDark
@Composable
private fun HejtoDeltaChipPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            Column(Modifier.padding(HejtoSpacing.l), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.m)) {
                HejtoDeltaChip(3, HejtoDeltaBaseline.HourAgo, tone = HejtoTone.Bad)
                HejtoDeltaChip(-2, HejtoDeltaBaseline.SinceOpen, tone = HejtoTone.Good)
                HejtoDeltaChip(0, HejtoDeltaBaseline.YesterdaySameTime)
                HejtoDeltaChip(-4, HejtoDeltaBaseline.WeekAgo, tone = HejtoTone.Good)
                HejtoDeltaChip(7, HejtoDeltaBaseline.MonthAgo)
                HejtoDeltaChip(null, HejtoDeltaBaseline.SinceOpen)
                HejtoDeltaChip(12, HejtoDeltaBaseline.HourAgo, tone = HejtoTone.Good, stale = true)
            }
        }
    }
}
