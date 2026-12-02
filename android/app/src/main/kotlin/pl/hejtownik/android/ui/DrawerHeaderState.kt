package pl.hejtownik.android.ui

import pl.hejtownik.android.profile.ViewerAccount
import pl.hejtownik.android.settings.BannerSource

sealed interface DrawerBanner {
    data class Picture(val url: String) : DrawerBanner
    data object DefaultArt : DrawerBanner
    data object None : DrawerBanner
}

data class DrawerHeaderState(
    val name: String?,
    val avatarUrl: String?,
    val rank: String?,
    val rankColorHex: String?,
    val verified: Boolean,
    val sponsor: Boolean,
    val exSponsor: Boolean,
    val banner: DrawerBanner,

    val moderator: Boolean = false,
) {
    val isGuest: Boolean get() = name == null
}

fun drawerHeaderState(viewer: ViewerAccount?, source: BannerSource): DrawerHeaderState {
    val banner = when (source) {
        BannerSource.None -> DrawerBanner.None
        BannerSource.Default -> DrawerBanner.DefaultArt
        BannerSource.Own -> viewer?.backgroundUrl?.let { DrawerBanner.Picture(it) } ?: DrawerBanner.DefaultArt
    }
    return DrawerHeaderState(
        name = viewer?.username,
        avatarUrl = viewer?.avatarUrl,
        rank = viewer?.rank,
        rankColorHex = viewer?.rankColorHex,
        verified = viewer?.verified ?: false,
        sponsor = viewer?.sponsor ?: false,
        exSponsor = viewer?.exSponsor ?: false,
        banner = banner,
        moderator = viewer?.moderatorLevel?.isModerator ?: false,
    )
}
