package pl.hejtownik.designsystem.component

import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtoTheme
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.MinTouchTarget

@Composable
fun HejtoSegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    groupLabel: String? = null,
) {
    val accent = HejtoTheme.accent
    val scheme = MaterialTheme.colorScheme
    val colors = SegmentedButtonDefaults.colors(
        activeContainerColor = accent.accent,
        activeContentColor = accent.onAccent,
        activeBorderColor = accent.accent,
        inactiveContainerColor = Color.Transparent,
        inactiveContentColor = scheme.onSurface,
        inactiveBorderColor = scheme.outline,
    )
    SingleChoiceSegmentedButtonRow(
        modifier = modifier
            .fillMaxWidth()

            .height(IntrinsicSize.Min)
            .then(if (groupLabel != null) Modifier.semantics { contentDescription = groupLabel } else Modifier),
    ) {
        options.forEachIndexed { index, label ->
            SegmentedButton(
                selected = index == selectedIndex,
                onClick = { if (index != selectedIndex) onSelect(index) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                modifier = Modifier.fillMaxHeight().heightIn(min = MinTouchTarget),
                colors = colors,

                icon = {},
                label = { Text(text = label, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge) },
            )
        }
    }
}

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
