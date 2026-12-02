package pl.hejtownik.android.nav

import androidx.annotation.StringRes
import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable
import pl.hejtownik.android.R

@Serializable
sealed interface MainDestination : NavKey {
    @Serializable
    data object Feed : MainDestination

    @Serializable
    data object Notifications : MainDestination

    @Serializable
    data object Profile : MainDestination
}

val mainTabs: List<MainDestination> = listOf(MainDestination.Feed, MainDestination.Notifications, MainDestination.Profile)

val MainDestination.titleRes: Int
    @StringRes get() = when (this) {
        MainDestination.Feed -> R.string.title_feed
        MainDestination.Notifications -> R.string.title_notifications
        MainDestination.Profile -> R.string.title_profile
    }
