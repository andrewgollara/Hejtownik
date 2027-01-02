package pl.hejtownik.designsystem.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import pl.hejtownik.designsystem.R
import pl.hejtownik.designsystem.text.polishPluralString
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtownikTheme

internal val SparklineLineWidth: Dp = 2.dp
internal val SparklineDotRadius: Dp = 3.dp
internal val SparklineHeight: Dp = 32.dp

@Composable
fun hejtoSparklineDescription(values: List<Float?>): String {
    val summary = summarizeSparkline(values)
    if (summary.isEmpty) return stringResource(R.string.ds_dv_sparkline_empty)
    val samples = polishPluralString(summary.samples, R.string.ds_dv_samples_one, R.string.ds_dv_samples_few, R.string.ds_dv_samples_many)
    val trend = stringResource(
        when (summary.trend) {
            HejtoTrend.Up -> R.string.ds_dv_trend_up
            HejtoTrend.Down -> R.string.ds_dv_trend_down
            HejtoTrend.Flat -> R.string.ds_dv_trend_flat
            HejtoTrend.Unknown -> R.string.ds_dv_trend_unknown
        },
    )
    val trendWithGaps = if (summary.gaps > 0) stringResource(R.string.ds_dv_sparkline_gaps, trend) else trend
    return stringResource(R.string.ds_dv_sparkline, samples, formatSparklineValue(summary.min!!), formatSparklineValue(summary.max!!), trendWithGaps)
}

@Composable
fun HejtoSparkline(
    values: List<Float?>,
    modifier: Modifier = Modifier,
    tone: HejtoTone = HejtoTone.Neutral,
    stale: Boolean = false,
    markExtremes: Boolean = true,
    height: Dp = SparklineHeight,
) {
    val scheme = MaterialTheme.colorScheme
    val lineColor = if (stale) scheme.outline else toneColors(tone, scheme).graphic
    val emptyColor = scheme.outline
    val description = hejtoSparklineDescription(values)
    val summary = summarizeSparkline(values)
    Canvas(
        modifier = modifier
            .height(height)
            .semantics {
                contentDescription = description
                role = Role.Image
            },
    ) {
        val inset = SparklineDotRadius.toPx()
        if (summary.isEmpty) {
            drawEmpty(emptyColor, inset)
        } else {
            drawSeries(sparklineGeometry(values, size.width, size.height, inset), lineColor, markExtremes)
        }
    }
}

private fun DrawScope.drawEmpty(color: Color, inset: Float) {
    val y = size.height / 2
    drawLine(
        color = color,
        start = Offset(inset, y),
        end = Offset(size.width - inset, y),
        strokeWidth = SparklineLineWidth.toPx(),
        cap = StrokeCap.Butt,
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 6.dp.toPx())),
    )
}

private fun DrawScope.drawSeries(geometry: SparklineGeometry, color: Color, markExtremes: Boolean) {
    val stroke = Stroke(width = SparklineLineWidth.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    for (segment in geometry.segments) {
        val path = Path().apply {
            moveTo(segment[0].x, segment[0].y)
            for (i in 1 until segment.size) lineTo(segment[i].x, segment[i].y)
        }
        drawPath(path, color, style = stroke)
    }
    val dot = SparklineDotRadius.toPx()
    for (single in geometry.singles) drawCircle(color, radius = dot * 0.75f, center = single)
    if (markExtremes) {
        geometry.min?.let { drawCircle(color, radius = dot * 0.75f, center = it) }
        geometry.max?.let { drawCircle(color, radius = dot * 0.75f, center = it) }
    }
    geometry.last?.let { drawCircle(color, radius = dot, center = it) }
}

object HejtoDataVizSamples {
    val Rising: List<Float?> = listOf(3f, 4f, 4f, 5f, 7f, 6f, 8f, 9f, 9f, 11f, 13f, 12f, 14f, 15f, 17f)
    val Falling: List<Float?> = Rising.reversed()
    val Steady: List<Float?> = List(14) { 6f }
    val WithGaps: List<Float?> = listOf(4f, 5f, 7f, null, null, null, 9f, 8f, null, 6f, 7f, 10f, 11f, 12f)
    val Single: List<Float?> = listOf(null, null, 5f)
    val Empty: List<Float?> = emptyList()
}

@PreviewLightDark
@Composable
private fun HejtoSparklinePreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            Column(Modifier.padding(HejtoSpacing.l), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(HejtoSpacing.m)) {
                HejtoSparkline(HejtoDataVizSamples.Rising, Modifier.fillMaxWidth())
                HejtoSparkline(HejtoDataVizSamples.Falling, Modifier.fillMaxWidth(), tone = HejtoTone.Bad)
                HejtoSparkline(HejtoDataVizSamples.WithGaps, Modifier.fillMaxWidth(), tone = HejtoTone.Good)
                HejtoSparkline(HejtoDataVizSamples.Steady, Modifier.fillMaxWidth())
                HejtoSparkline(HejtoDataVizSamples.Single, Modifier.fillMaxWidth())
                HejtoSparkline(HejtoDataVizSamples.Empty, Modifier.fillMaxWidth())
                HejtoSparkline(HejtoDataVizSamples.Rising, Modifier.fillMaxWidth(), stale = true)
            }
        }
    }
}
