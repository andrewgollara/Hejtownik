package pl.hejtownik.designsystem.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.theme.HejtoControlMetrics
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtoTheme
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.MinTouchTarget

@Composable
fun HejtoFilterButton(
    label: String,
    count: Int,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val accent = HejtoTheme.accent
    val inset = (MinTouchTarget - HejtoControlMetrics.chipHeight) / 2
    Box(modifier.heightIn(min = MinTouchTarget), contentAlignment = Alignment.Center) {
        Surface(
            onClick = onClick,
            shape = CircleShape,
            color = if (count > 0) colors.secondaryContainer else Color.Transparent,
            contentColor = if (count > 0) colors.onSecondaryContainer else colors.onSurface,
            border = if (count > 0) null else BorderStroke(HejtoControlMetrics.chipOutline, colors.outline),
            modifier = Modifier
                .padding(vertical = inset)
                .semantics { contentDescription = description },
        ) {
            Row(
                modifier = Modifier
                    .heightIn(min = HejtoControlMetrics.chipHeight)
                    .padding(start = HejtoSpacing.m, end = if (count > 0) HejtoSpacing.xs else HejtoSpacing.l),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s),
            ) {
                Icon(imageVector = HejtoIcons.Filter, contentDescription = null, modifier = Modifier.size(HejtoSpacing.xl))
                Text(text = label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                if (count > 0) {
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = HejtoSpacing.xl, minHeight = HejtoSpacing.xl)
                            .background(accent.accent, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = count.toString(),
                            style = MaterialTheme.typography.labelMedium,
                            color = accent.onAccent,
                            modifier = Modifier.padding(horizontal = HejtoSpacing.xs),
                        )
                    }
                }
            }
        }
    }
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun HejtoFilterButtonPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            Row(Modifier.padding(HejtoSpacing.l), horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.m)) {
                HejtoFilterButton(label = "Filtry", count = 0, description = "Filtry", onClick = {})
                HejtoFilterButton(label = "Filtry", count = 2, description = "Filtry, aktywne: 2", onClick = {})
            }
        }
    }
}
