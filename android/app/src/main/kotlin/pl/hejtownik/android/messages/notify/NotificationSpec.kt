package pl.hejtownik.android.messages.notify

import pl.hejtownik.android.messages.MessageCandidate
import pl.hejtownik.android.settings.MessageTextMode

interface NotifyStrings {
    val newMessage: String

    val newMessages: String

    val newReply: String
    val newReplies: String

    fun repliesCount(count: Int): String

    val shortcutLabel: String

    val testBubbleLine: String

    val replyAction: String
    val replyInputLabel: String
    val markReadAction: String

    val openAction: String

    val notSent: String
    val notConfirmed: String

    fun notSentWith(reply: String): String
    fun notConfirmedWith(reply: String): String
}

enum class NotificationVisibility { Public, Private }

object NotificationPrivacy {
    fun visibility(mode: MessageTextMode): NotificationVisibility = if (mode == MessageTextMode.Always) NotificationVisibility.Public else NotificationVisibility.Private

    fun hasPublicVersion(mode: MessageTextMode): Boolean = mode != MessageTextMode.Always

    fun lineText(mode: MessageTextMode, excerpt: String?, strings: NotifyStrings): String =
        if (mode == MessageTextMode.Never) strings.newMessage else excerpt?.takeIf { it.isNotBlank() } ?: strings.newMessage

    fun mustCancelExisting(previous: MessageTextMode, next: MessageTextMode): Boolean = previous != next
}

class BubbleSpec(
    val intent: PendingIntentSpec,
    val shortcutId: String,
    val autoExpand: Boolean = false,
    val suppressNotification: Boolean = false,
    val desiredHeightDp: Int = BUBBLE_HEIGHT_DP,
)

const val BUBBLE_HEIGHT_DP = 600

class BubbleContext(val sdk: Int, val bubblesEnabled: Boolean) {
    companion object {
        val Off = BubbleContext(0, false)
    }
}

object BubblePolicy {
    const val MIN_SDK = 30

    fun available(sdk: Int): Boolean = sdk >= MIN_SDK

    fun wanted(context: BubbleContext): Boolean = available(context.sdk) && context.bubblesEnabled
}

object NotificationIds {
    const val CHANNEL_MESSAGES = "messages"
    const val CHANNEL_REPLIES = "replies"

    const val CHANNEL_QUESTS = "quests"

    const val MESSAGE_ID = 54_001
    const val SUMMARY_ID = 54_002
    const val REPLIES_ID = 54_003

    const val QUEST_OFFER_ID = 130_001
    const val QUEST_ENDING_ID = 130_002
    const val GROUP_MESSAGES = "pl.hejtownik.app.messages"
}

data class StyledLine(val text: String, val whenMillis: Long?, val personKey: String)

const val NOTIFICATION_LINE_LIMIT = 300

val StyledLine.isOwn: Boolean get() = personKey.isBlank()

const val MAX_STYLE_LINES = 8

fun mergeLines(previous: List<StyledLine>, next: StyledLine, max: Int = MAX_STYLE_LINES): List<StyledLine> {
    val merged = if (previous.lastOrNull() == next) previous else previous + next
    return merged.takeLast(max)
}

class MessageNotificationSpec(
    val tag: String,
    val id: Int,
    val channel: String,
    val personKey: String,
    val personName: String,
    val lineText: String,
    val whenMillis: Long?,
    val visibility: NotificationVisibility,
    val publicText: String?,
    val group: String,
    val contentIntent: PendingIntentSpec,
    val onlyAlertOnce: Boolean,
    val actions: List<NotificationActionSpec>,
    val shortcut: ShortcutSpec?,
    val bubble: BubbleSpec?,
) {
    val autoCancel: Boolean get() = true
    val categoryIsMessage: Boolean get() = true

    override fun toString(): String = "MessageNotificationSpec(tag=$tag, channel=$channel)"
}

fun buildMessageSpec(
    candidate: MessageCandidate,
    mode: MessageTextMode,
    strings: NotifyStrings,
    alreadyShown: Boolean,
    bubbles: BubbleContext = BubbleContext.Off,
): MessageNotificationSpec? {
    val intent = PendingIntentSpec.openConversation(candidate.conversationUuid) ?: return null
    val reply = PendingIntentSpec.reply(candidate.conversationUuid) ?: return null
    val markRead = PendingIntentSpec.markReadAction(candidate.conversationUuid) ?: return null
    val shortcut = if (BubblePolicy.wanted(bubbles)) ShortcutPolicy.build(candidate.conversationUuid, candidate.sender, bubbles.sdk, strings) else null
    val bubble = shortcut?.let { s -> PendingIntentSpec.bubble(candidate.conversationUuid)?.let { BubbleSpec(intent = it, shortcutId = s.id) } }
    return MessageNotificationSpec(
        tag = candidate.conversationUuid,
        id = NotificationIds.MESSAGE_ID,
        channel = NotificationIds.CHANNEL_MESSAGES,
        personKey = candidate.sender,
        personName = "@" + candidate.sender,
        lineText = NotificationPrivacy.lineText(mode, candidate.excerpt, strings),
        whenMillis = candidate.sentAt?.toEpochMilliseconds(),
        visibility = NotificationPrivacy.visibility(mode),
        publicText = if (NotificationPrivacy.hasPublicVersion(mode)) strings.newMessage else null,
        group = NotificationIds.GROUP_MESSAGES,
        contentIntent = intent,
        onlyAlertOnce = alreadyShown,
        actions = listOf(
            NotificationActionSpec(NotificationActionKind.Reply, strings.replyAction, reply, authenticationRequired = true, remoteInputKey = REPLY_INPUT_KEY, remoteInputLabel = strings.replyInputLabel),
            NotificationActionSpec(NotificationActionKind.MarkRead, strings.markReadAction, markRead, authenticationRequired = true),
        ),

        shortcut = if (bubble != null) shortcut else null,
        bubble = bubble,
    )
}

const val REPLY_INPUT_KEY = "reply"

enum class NotificationActionKind { Reply, MarkRead }

class NotificationActionSpec(
    val kind: NotificationActionKind,
    val label: String,
    val intent: PendingIntentSpec,
    val authenticationRequired: Boolean,
    val remoteInputKey: String? = null,
    val remoteInputLabel: String? = null,
    val allowGeneratedReplies: Boolean = false,
) {
    override fun toString(): String = "NotificationActionSpec(kind=$kind)"
}

fun needsGroupSummary(activeConversationNotifications: Int): Boolean = activeConversationNotifications >= 2

const val TEST_BUBBLE_CONVERSATION = "bubble-test"
const val TEST_BUBBLE_SENDER = "dymek-test"

fun buildTestBubbleSpec(sdk: Int, strings: NotifyStrings): MessageNotificationSpec? {
    val bubbles = BubbleContext(sdk, bubblesEnabled = true)
    if (!BubblePolicy.wanted(bubbles)) return null
    val intent = PendingIntentSpec.openConversation(TEST_BUBBLE_CONVERSATION) ?: return null
    val shortcut = ShortcutPolicy.build(TEST_BUBBLE_CONVERSATION, TEST_BUBBLE_SENDER, sdk, strings) ?: return null
    val bubble = PendingIntentSpec.bubble(TEST_BUBBLE_CONVERSATION)?.let { BubbleSpec(intent = it, shortcutId = shortcut.id) } ?: return null
    return MessageNotificationSpec(
        tag = TEST_BUBBLE_CONVERSATION,
        id = NotificationIds.MESSAGE_ID,
        channel = NotificationIds.CHANNEL_MESSAGES,
        personKey = TEST_BUBBLE_SENDER,
        personName = "@$TEST_BUBBLE_SENDER",
        lineText = strings.testBubbleLine,
        whenMillis = null,
        visibility = NotificationVisibility.Public,
        publicText = null,
        group = NotificationIds.GROUP_MESSAGES,
        contentIntent = intent,
        onlyAlertOnce = false,
        actions = emptyList(),
        shortcut = shortcut,
        bubble = bubble,
    )
}
