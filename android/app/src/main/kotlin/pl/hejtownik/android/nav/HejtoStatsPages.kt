package pl.hejtownik.android.nav

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
data object HejtoStatsPage : NavKey

@Serializable
data class HejtoStatsRankingPage(val tag: String) : NavKey

@Serializable
data class HejtoStatsUserPage(val name: String) : NavKey
