package pl.hejtownik.android.nav

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
data object CommandCenterPage : NavKey

@Serializable
data object CommandCenterDemoPage : NavKey

@Serializable
data object ReportsPage : NavKey

@Serializable
data class ReportGroupPage(val type: String, val identifier: String) : NavKey
