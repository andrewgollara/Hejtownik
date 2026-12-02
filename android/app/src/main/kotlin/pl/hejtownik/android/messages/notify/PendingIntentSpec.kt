package pl.hejtownik.android.messages.notify

class PendingIntentSpec private constructor(
    val kind: PendingIntentKind,

    val conversation: String?,
) {

    val target: PendingIntentTarget get() = kind.target

    val action: String get() = kind.action

    val identityHost: String get() = if (conversation != null) CONVERSATION_HOST else REPLIES_HOST
    val identityPath: String? get() = conversation

    val isPendingIntent: Boolean get() = kind.isPendingIntent

    val identityUri: String get() = "$SCHEME://$identityHost" + (identityPath?.let { "/$it" } ?: "")

    val mutable: Boolean get() = kind.mutable

    val filterKey: List<String> get() = listOf(target.name, action, identityUri)

    fun filterEquals(other: PendingIntentSpec): Boolean = filterKey == other.filterKey

    override fun equals(other: Any?): Boolean = other is PendingIntentSpec && other.kind == kind && other.conversation == conversation
    override fun hashCode(): Int = 31 * kind.hashCode() + (conversation?.hashCode() ?: 0)
    override fun toString(): String = "PendingIntentSpec(kind=$kind, conversation=$conversation)"

    companion object {
        const val SCHEME = "hejtownik-internal"
        const val CONVERSATION_HOST = "conv"
        const val REPLIES_HOST = "replies"

        const val EXTRA_CONVERSATION = "pl.hejtownik.app.extra.CONVERSATION"

        const val EXTRA_OPEN = "pl.hejtownik.app.extra.OPEN"
        const val OPEN_NOTIFICATIONS = "notifications"

        val CONVERSATION_ID = Regex("^[A-Za-z0-9-]{1,64}$")

        private fun forConversation(kind: PendingIntentKind, uuid: String): PendingIntentSpec? =
            uuid.takeIf { CONVERSATION_ID.matches(it) }?.let { PendingIntentSpec(kind, it) }

        fun openConversation(uuid: String): PendingIntentSpec? = forConversation(PendingIntentKind.OpenConversation, uuid)

        fun reply(uuid: String): PendingIntentSpec? = forConversation(PendingIntentKind.Reply, uuid)

        fun markReadAction(uuid: String): PendingIntentSpec? = forConversation(PendingIntentKind.MarkRead, uuid)

        fun bubble(uuid: String): PendingIntentSpec? = forConversation(PendingIntentKind.Bubble, uuid)

        fun shortcut(uuid: String): PendingIntentSpec? = forConversation(PendingIntentKind.Shortcut, uuid)

        fun openReplies(): PendingIntentSpec = PendingIntentSpec(PendingIntentKind.OpenReplies, null)

        fun parseConversationId(data: String?, extra: String?): String? {
            val prefix = "$SCHEME://$CONVERSATION_HOST/"
            if (data == null || !data.startsWith(prefix)) return null
            val id = data.removePrefix(prefix).takeIf { CONVERSATION_ID.matches(it) } ?: return null
            if (extra != null && extra != id) return null
            return id
        }
    }
}

enum class PendingIntentTarget { ConversationActivity, MainActivity, ReplyReceiver, MarkReadReceiver }

enum class PendingIntentKind(val action: String, val target: PendingIntentTarget, val mutable: Boolean, val isPendingIntent: Boolean = true) {
    OpenConversation("pl.hejtownik.app.internal.OPEN_CONVERSATION", PendingIntentTarget.ConversationActivity, mutable = false),
    OpenReplies("pl.hejtownik.app.internal.OPEN_REPLIES", PendingIntentTarget.MainActivity, mutable = false),
    Reply("pl.hejtownik.app.internal.REPLY", PendingIntentTarget.ReplyReceiver, mutable = true),
    MarkRead("pl.hejtownik.app.internal.MARK_READ", PendingIntentTarget.MarkReadReceiver, mutable = false),
    Bubble("pl.hejtownik.app.internal.BUBBLE", PendingIntentTarget.ConversationActivity, mutable = true),
    Shortcut("pl.hejtownik.app.internal.SHORTCUT", PendingIntentTarget.ConversationActivity, mutable = false, isPendingIntent = false),
}
