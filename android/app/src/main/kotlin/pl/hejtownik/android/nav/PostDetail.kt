package pl.hejtownik.android.nav

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
data class PostDetail(val slug: String, val fromNotification: Boolean = false, val commentUuid: String? = null) : NavKey
