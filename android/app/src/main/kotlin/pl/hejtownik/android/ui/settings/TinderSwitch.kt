package pl.hejtownik.android.ui.settings

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import pl.hejtownik.android.R
import pl.hejtownik.android.settings.LocalSettings
import pl.hejtownik.designsystem.component.HejtoSwitchRow
import pl.hejtownik.designsystem.icon.HejtoIcons

@Composable
internal fun ColumnScope.TinderSwitchRow(enabled: Boolean, onChange: (Boolean) -> Unit) {
    HejtoSwitchRow(
        label = stringResource(R.string.settings_tinder),
        infoNote = stringResource(R.string.settings_tinder_note),
        checked = enabled,
        onCheckedChange = onChange,
        icon = HejtoIcons.Star,
    )
}

internal fun LocalSettings.tinderSwitchInPrivacy(): Boolean = hejtoTinder && !elite.unlocked
