package pl.hejtownik.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import pl.hejtownik.designsystem.R
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtownikTheme

@Composable
private fun HejtoSeverity.label(): String = stringResource(
    when (this) {
        HejtoSeverity.Info -> R.string.ds_dv_severity_info
        HejtoSeverity.Warn -> R.string.ds_dv_severity_warn
        HejtoSeverity.Alert -> R.string.ds_dv_severity_alert
    },
)

@Composable
private fun HejtoSeverity.icon(): ImageVector = when (this) {
    HejtoSeverity.Info -> HejtoIcons.Info
    HejtoSeverity.Warn, HejtoSeverity.Alert -> HejtoIcons.Error
}

@Composable
fun HejtoSeverityChip(severity: HejtoSeverity, modifier: Modifier = Modifier, calm: Boolean = false) {
    val coloured = if (calm && severity == HejtoSeverity.Alert) HejtoSeverity.Warn else severity
    val colors = toneColors(coloured.tone(), MaterialTheme.colorScheme)
    val label = severity.label()
    val spoken = stringResource(R.string.ds_dv_severity_spoken, label)
    Surface(
        modifier = modifier.clearAndSetSemantics { contentDescription = spoken },
        color = colors.container,
        contentColor = colors.onContainer,
        shape = RoundedCornerShape(percent = 50),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = HejtoSpacing.s, vertical = HejtoSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.xs),
        ) {
            Icon(severity.icon(), contentDescription = null, modifier = Modifier.size(14.dp))
            Text(text = label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
    }
}

@PreviewLightDark
@Composable
private fun HejtoSeverityChipPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            Column(Modifier.padding(HejtoSpacing.l), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
                HejtoSeverity.entries.forEach { HejtoSeverityChip(it) }
            }
        }
    }
}
