package pl.hejtownik.android.settings

import pl.hejtownik.designsystem.theme.HejtoLook

enum class BannerSource(val stored: String) {
    Own("own"),
    Default("default"),
    None("none"),
    ;

    companion object {

        fun fromStored(value: String?): BannerSource = entries.firstOrNull { it.stored == value } ?: Own
    }
}

fun LocalSettings.withDefaultLook(): LocalSettings {
    val defaults = LocalSettings()
    return copy(dynamicColor = defaults.dynamicColor, look = HejtoLook.Default, bannerSource = defaults.bannerSource)
}

fun LocalSettings.withDefaultAppearance(): LocalSettings = withDefaultLook().withDefaultDisplay()

fun LocalSettings.isDefaultAppearance(): Boolean = withDefaultAppearance() == this
