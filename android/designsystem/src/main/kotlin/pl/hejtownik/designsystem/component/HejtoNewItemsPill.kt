package pl.hejtownik.designsystem.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import pl.hejtownik.designsystem.R
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.text.polishPluralString
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.HejtoTheme
import pl.hejtownik.designsystem.theme.MinTouchTarget

const val HejtoNewItemsCap = 99

@Composable
internal fun hejtoNewItemsText(count: Int): String =
    if (count > HejtoNewItemsCap) stringResource(R.string.ds_dv_new_overflow)
    else polishPluralString(count, R.string.ds_dv_new_one, R.string.ds_dv_new_few, R.string.ds_dv_new_many)

@Composable
fun HejtoNewItemsPill(count: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    if (count <= 0) return
    val accent = HejtoTheme.accent
    val text = hejtoNewItemsText(count)
    val announced = rememberThrottledAnnouncement(text)
    val label = stringResource(R.string.ds_dv_new_scroll_top)
    Box(
        modifier = modifier
            .heightIn(min = MinTouchTarget)
            .clickable(onClickLabel = label, role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = announced
                liveRegion = LiveRegionMode.Polite
            }
            .padding(horizontal = HejtoSpacing.xs),
        contentAlignment = Alignment.Center,
    ) {
        Surface(color = accent.accent, contentColor = accent.onAccent, shape = RoundedCornerShape(percent = 50)) {
            Row(
                modifier = Modifier.padding(start = HejtoSpacing.s, end = HejtoSpacing.m, top = HejtoSpacing.xs, bottom = HejtoSpacing.xs).clearAndSetSemantics { },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.xs),
            ) {
                Icon(HejtoIcons.ExpandLess, contentDescription = null, modifier = Modifier.size(20.dp))
                Text(text = text, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
        }
    }
}

@PreviewLightDark
@Composable
private fun HejtoNewItemsPillPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            Column(Modifier.padding(HejtoSpacing.l), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
                HejtoNewItemsPill(1, onClick = {})
                HejtoNewItemsPill(3, onClick = {})
                HejtoNewItemsPill(12, onClick = {})
                HejtoNewItemsPill(240, onClick = {})
            }
        }
    }
}
