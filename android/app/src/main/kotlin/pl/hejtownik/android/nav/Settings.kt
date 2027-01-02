package pl.hejtownik.android.nav

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
data object Settings : NavKey

@Serializable
data object About : NavKey

@Serializable
data object BlockedUsers : NavKey

@Serializable
data object TagLists : NavKey

@Serializable
data object MuteList : NavKey

@Serializable
data object Warnings : NavKey

@Serializable
data object Bans : NavKey

@Serializable
data object ProfileImages : NavKey

@Serializable
data object Licenses : NavKey

@Serializable
data class LoreGuide(val celebrate: Boolean = false) : NavKey

@Serializable
data object MemorialTextsEditor : NavKey

@Serializable
data object QuestAutomationSettings : NavKey

@Serializable
data object RouteSettings : NavKey
