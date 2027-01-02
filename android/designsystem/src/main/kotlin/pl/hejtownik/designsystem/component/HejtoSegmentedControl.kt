package pl.hejtownik.designsystem.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import pl.hejtownik.designsystem.theme.HejtoControlMetrics
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtoTheme
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.HejtoSettingsMetrics

@Composable
fun HejtoSegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    groupLabel: String? = null,
    minHeight: Dp = HejtoSettingsMetrics.segmentedHeight,
) {
    val accent = HejtoTheme.accent
    val scheme = MaterialTheme.colorScheme
    val labelStyle = MaterialTheme.typography.labelLarge
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val semanticsOfGroup = if (groupLabel != null) Modifier.semantics { contentDescription = groupLabel } else Modifier
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val segmentWidth = maxWidth / options.size - SegmentPadding * 2
        val stacked = options.any { label ->
            label.split(' ').any { word -> with(density) { measurer.measure(word, labelStyle).size.width.toDp() } > segmentWidth }
        }
        if (stacked) {
            Column(semanticsOfGroup.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
                options.forEachIndexed { index, label ->
                    val selected = index == selectedIndex
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = if (selected) accent.accent else Color.Transparent,
                        contentColor = if (selected) accent.onAccent else scheme.onSurface,
                        border = BorderStroke(HejtoControlMetrics.chipOutline, if (selected) accent.accent else scheme.outline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = HejtoSettingsMetrics.rowMinHeight)
                            .selectable(selected = selected, role = Role.RadioButton, onClick = { if (!selected) onSelect(index) }),
                    ) {
                        Box(Modifier.padding(horizontal = SegmentPadding, vertical = HejtoSpacing.s), contentAlignment = Alignment.Center) {
                            Text(text = label, style = labelStyle, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        } else {
            val colors = SegmentedButtonDefaults.colors(
                activeContainerColor = accent.accent,
                activeContentColor = accent.onAccent,
                activeBorderColor = accent.accent,
                inactiveContainerColor = Color.Transparent,
                inactiveContentColor = scheme.onSurface,
                inactiveBorderColor = scheme.outline,
            )

            CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides minHeight) {
                SingleChoiceSegmentedButtonRow(

                    modifier = semanticsOfGroup.fillMaxWidth().height(IntrinsicSize.Min),
                ) {
                    options.forEachIndexed { index, label ->
                        SegmentedButton(
                            selected = index == selectedIndex,
                            onClick = { if (index != selectedIndex) onSelect(index) },
                            shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                            modifier = Modifier.fillMaxHeight().heightIn(min = minHeight),
                            colors = colors,

                            icon = {},
                            label = { Text(text = label, maxLines = 2, overflow = TextOverflow.Ellipsis, style = labelStyle) },
                        )
                    }
                }
            }
        }
    }
}

private val SegmentPadding = HejtoSpacing.m

@PreviewLightDark
@PreviewFontScale
@Composable
private fun HejtoSegmentedControlPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            HejtoSegmentedControl(
                options = listOf("Najstarsze", "Najnowsze", "Najlepsze"),
                selectedIndex = 1,
                onSelect = {},
                modifier = Modifier.padding(HejtoSpacing.l),
            )
        }
    }
}
