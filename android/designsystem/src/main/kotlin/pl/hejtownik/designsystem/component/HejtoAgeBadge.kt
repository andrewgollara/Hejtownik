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
fun HejtoAgeBadge(ageMillis: Long, modifier: Modifier = Modifier, calm: Boolean = false) {
    val step = hejtoAgeStep(ageMillis)
    val age = hejtoAge(ageMillis)
    val tone = step.tone().let { if (calm && (it == HejtoTone.Bad || it == HejtoTone.Critical)) HejtoTone.Notice else it }
    val colors = toneColors(tone, MaterialTheme.colorScheme)
    val from = hejtoAgeSpokenFrom(age)
    val spoken = stringResource(
        when (step) {
            HejtoAgeStep.Fresh, HejtoAgeStep.Notice -> R.string.ds_dv_age_spoken
            HejtoAgeStep.Late -> R.string.ds_dv_age_spoken_late
            HejtoAgeStep.Overdue -> R.string.ds_dv_age_spoken_overdue
        },
        from,
    )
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
            if (step == HejtoAgeStep.Late || step == HejtoAgeStep.Overdue) {
                Icon(HejtoIcons.Error, contentDescription = null, modifier = Modifier.size(14.dp))
            }
            Text(text = hejtoAgeShort(age), style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
    }
}

@PreviewLightDark
@Composable
private fun HejtoAgeBadgePreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            Column(Modifier.padding(HejtoSpacing.l), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
                HejtoAgeBadge(4 * 60_000L)
                HejtoAgeBadge(45 * 60_000L)
                HejtoAgeBadge(3 * 3_600_000L)
                HejtoAgeBadge(9 * 3_600_000L)
            }
        }
    }
}
