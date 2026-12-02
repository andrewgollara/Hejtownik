package pl.hejtownik.android.messages

import pl.hejtownik.android.nav.cleanUsernameOrNull
import pl.hejtownik.android.nav.isPlainConversationId
import pl.hejtownik.core.model.Conversation
import pl.hejtownik.core.model.ConversationStatus
import kotlin.time.Instant

class MessageCandidate(
    val conversationUuid: String,
    val messageUuid: String,

    val sender: String,
    val excerpt: String?,
    val sentAt: Instant?,
) {
    override fun toString(): String = "MessageCandidate(conversation=$conversationUuid, message=$messageUuid)"
}

class Selection(val candidates: List<MessageCandidate>, val seen: Map<String, String>, val silent: Boolean)

const val NOTIFICATION_EXCERPT_LIMIT = 300

fun selectCandidates(conversations: List<Conversation>, me: String, announced: Map<String, String>, baselined: Boolean): Selection {
    if (!baselined) {
        val seen = LinkedHashMap<String, String>()
        for (conversation in conversations) {
            val last = conversation.lastMessage ?: continue
            if (isPlainConversationId(conversation.uuid) && isPlainConversationId(last.uuid)) seen[conversation.uuid] = last.uuid
        }
        return Selection(emptyList(), seen, silent = true)
    }
    val candidates = mutableListOf<MessageCandidate>()
    for (conversation in conversations) {
        if (conversation.status != ConversationStatus.Active || conversation.isRead) continue
        val last = conversation.lastMessage ?: continue
        if (!isPlainConversationId(conversation.uuid) || !isPlainConversationId(last.uuid)) continue
        if (announced[conversation.uuid] == last.uuid) continue
        val author = last.author?.username ?: continue
        if (author.equals(me, ignoreCase = true)) continue
        val sender = cleanUsernameOrNull(author) ?: continue
        val text = (last.excerpt?.takeIf { it.isNotBlank() } ?: last.content).let { MessageText.inline(it, NOTIFICATION_EXCERPT_LIMIT) }.takeIf { it.isNotEmpty() }
        candidates += MessageCandidate(conversation.uuid, last.uuid, sender, text, last.createdAt)
    }
    return Selection(candidates, candidates.associate { it.conversationUuid to it.messageUuid }, silent = false)
}
