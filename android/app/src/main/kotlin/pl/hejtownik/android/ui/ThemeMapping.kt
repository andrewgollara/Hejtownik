package pl.hejtownik.android.ui

import pl.hejtownik.android.settings.ThemeChoice
import pl.hejtownik.designsystem.theme.ThemeMode

fun ThemeChoice.toThemeMode(): ThemeMode = when (this) {
    ThemeChoice.System -> ThemeMode.System
    ThemeChoice.Light -> ThemeMode.Light
    ThemeChoice.Dark -> ThemeMode.Dark
    ThemeChoice.Amoled -> ThemeMode.Amoled
}
