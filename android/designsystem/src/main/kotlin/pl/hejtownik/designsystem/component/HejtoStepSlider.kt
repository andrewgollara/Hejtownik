package pl.hejtownik.designsystem.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtoTheme
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.math.roundToInt

@Composable
fun HejtoStepSlider(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    groupLabel: String? = null,
    disabledStateDescription: String? = null,
) {
    require(labels.size >= 2) { "a slider with fewer than two ticks has nothing to choose" }
    val last = labels.lastIndex
    val current = selectedIndex.coerceIn(0, last)
    val scheme = MaterialTheme.colorScheme
    val accent = HejtoTheme.accent
    Column(modifier.fillMaxWidth()) {
        Box(
            Modifier.semantics(mergeDescendants = true) {
                stateDescription = if (!enabled && disabledStateDescription != null) disabledStateDescription else labels[current]
                if (groupLabel != null) contentDescription = groupLabel
            },
        ) {
            Slider(
                value = current.toFloat(),
                onValueChange = { value ->
                    val index = value.roundToInt().coerceIn(0, last)
                    if (index != current) onSelect(index)
                },
                valueRange = 0f..last.toFloat(),
                steps = last - 1,
                enabled = enabled,
                colors = SliderDefaults.colors(
                    thumbColor = accent.accent,
                    activeTrackColor = accent.accent,
                    activeTickColor = accent.onAccent,
                    inactiveTrackColor = scheme.surfaceContainerHighest,
                    inactiveTickColor = scheme.onSurfaceVariant,
                ),
            )
        }
        TickLabels(labels = labels, selectedIndex = if (enabled) current else null, enabled = enabled)
    }
}

@Composable
private fun TickLabels(labels: List<String>, selectedIndex: Int?, enabled: Boolean) {
    val inset: Dp = HejtoSpacing.m
    val dim = if (enabled) 1f else 0.38f
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints {
        val style = if (maxWidth < NarrowWidth) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium

        val gapWidth = (maxWidth - inset * 2) / (labels.size - 1)
        val fits = labels.all { label -> with(density) { measurer.measure(label, style).size.width.toDp() } <= gapWidth }
        if (!fits) {
            if (selectedIndex != null) {
                Text(
                    text = labels[selectedIndex],
                    style = style,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = HejtoSpacing.xs).clearAndSetSemantics { },
                )
            }
            return@BoxWithConstraints
        }
        Layout(
            content = {
                labels.forEachIndexed { index, label ->
                    val selected = index == selectedIndex
                    Text(
                        text = label,
                        style = style,
                        fontWeight = if (selected) FontWeight.Bold else null,
                        color = (if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant).copy(alpha = dim),
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            },
            modifier = Modifier.fillMaxWidth().padding(top = HejtoSpacing.xs).clearAndSetSemantics { },
        ) { measurables, constraints ->
            val width = constraints.maxWidth
            val insetPx = inset.roundToPx()
            val track = (width - 2 * insetPx).coerceAtLeast(0)
            val gap = track / (measurables.size - 1)
            val placeables = measurables.map { it.measure(Constraints(maxWidth = gap.coerceAtLeast(1))) }
            val height = placeables.maxOf { it.height }
            layout(width, height) {
                placeables.forEachIndexed { index, placeable ->
                    val centre = insetPx + gap * index
                    placeable.placeRelative((centre - placeable.width / 2).coerceIn(0, (width - placeable.width).coerceAtLeast(0)), 0)
                }
            }
        }
    }
}

private val NarrowWidth: Dp = 320.dp

@PreviewLightDark
@PreviewFontScale
@Composable
private fun HejtoStepSliderPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            Column(Modifier.padding(HejtoSpacing.l)) {
                HejtoStepSlider(labels = listOf("Mała", "Normalna", "Duża", "Bardzo duża"), selectedIndex = 2, onSelect = {}, groupLabel = "Rozmiar czcionki")
                HejtoStepSlider(labels = listOf("Mała", "Normalna", "Duża", "Bardzo duża"), selectedIndex = 1, onSelect = {}, enabled = false)
            }
        }
    }
}
