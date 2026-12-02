package pl.hejtownik.android.messages

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import pl.hejtownik.core.model.Conversation
import pl.hejtownik.core.model.MessagingAccess
import kotlin.time.Instant

data class MessagingState(
    val account: String? = null,
    val access: MessagingAccess = MessagingAccess.Unknown,
    val cardDismissed: Boolean = false,
    val bubbleOffered: Boolean = false,
    val baselined: Boolean = false,
    val notBefore: Instant? = null,
    val unreadConversations: Int = 0,
    val unreadNotifications: Int = 0,
    val announced: Map<String, String> = emptyMap(),
    val repliesWatermark: Instant? = null,
) {

    fun forAccount(name: String?): MessagingState = if (sameAccount(account, name)) this else MessagingState(account = name)

    fun withSeen(conversation: String, message: String): MessagingState {
        if (announced[conversation] == message && announced.keys.last() == conversation) return this
        val next = LinkedHashMap(announced)
        next.remove(conversation)
        next[conversation] = message
        while (next.size > MAX_ANNOUNCED) next.remove(next.keys.first())
        return copy(announced = next)
    }

    fun withSeen(seen: Map<String, String>): MessagingState = seen.entries.fold(this) { state, (conversation, message) -> state.withSeen(conversation, message) }

    fun withBubbleOffered(): MessagingState = if (bubbleOffered) this else copy(bubbleOffered = true)

    override fun toString(): String = "MessagingState(access=$access, baselined=$baselined, announced=${announced.size})"

    companion object {
        const val MAX_ANNOUNCED = 50

        fun sameAccount(a: String?, b: String?): Boolean = if (a == null || b == null) a == null && b == null else a.equals(b, ignoreCase = true)
    }
}

interface MessagingStateStore {
    val state: StateFlow<MessagingState>

    fun update(transform: (MessagingState) -> MessagingState)

    suspend fun commit(transform: (MessagingState) -> MessagingState)
}

class MemoryMessagingState(initial: MessagingState = MessagingState()) : MessagingStateStore {
    private val flow = MutableStateFlow(initial)
    override val state: StateFlow<MessagingState> = flow.asStateFlow()
    override fun update(transform: (MessagingState) -> MessagingState) = flow.update(transform)
    override suspend fun commit(transform: (MessagingState) -> MessagingState) = flow.update(transform)
}

class MessageSeen(private val store: MessagingStateStore) {

    fun listShown(account: String?, conversations: List<Conversation>) {
        if (account == null) return
        val pairs = conversations.mapNotNull { c -> c.lastMessage?.let { c.uuid to it.uuid } }
        if (pairs.isEmpty()) return
        store.update { it.forAccount(account).withSeen(pairs.toMap()) }
    }

    fun messageShown(account: String?, conversation: String, message: String) {
        if (account == null) return
        store.update { it.forAccount(account).withSeen(conversation, message) }
    }
}
