package pl.hejtownik.designsystem.component

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import pl.hejtownik.designsystem.theme.HejtownikTheme

@Composable
fun HejtoSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    supportingText: String? = null,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    keywords: String = "",
    infoNote: String? = null,
) {
    if (!settingsRowShown(label, supportingText, keywords, infoNote)) return

    val dimmed = if (enabled) 1f else 0.38f
    SettingsRowFrame(
        title = label,
        modifier = modifier.toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange),
        icon = icon,
        iconAlpha = dimmed,
        titleColor = MaterialTheme.colorScheme.onSurface.copy(alpha = dimmed),
        supportingText = supportingText,
        supportingColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = dimmed),
        infoNote = infoNote,
        end = { Switch(checked = checked, onCheckedChange = null, enabled = enabled) },
    )
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun HejtoSwitchRowPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            var checked by remember { mutableStateOf(true) }
            HejtoSwitchRow(
                label = "Zapamiętaj hasło",
                supportingText = "Potrzebne, żeby sesja odnawiała się sama.",
                checked = checked,
                onCheckedChange = { checked = it },
                modifier = Modifier.padding(16.dp),
            )
        }
    }
}
