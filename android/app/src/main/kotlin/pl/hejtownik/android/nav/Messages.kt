package pl.hejtownik.android.nav

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
data object MessagesPage : NavKey

@Serializable
data class ConversationPage(val uuid: String) : NavKey

@Serializable
data object NewConversationPage : NavKey

@Serializable
data class StartConversationPage(val username: String) : NavKey

private val ConversationId = Regex("^[A-Za-z0-9-]{1,64}$")

internal fun isPlainConversationId(uuid: String): Boolean = ConversationId.matches(uuid)
