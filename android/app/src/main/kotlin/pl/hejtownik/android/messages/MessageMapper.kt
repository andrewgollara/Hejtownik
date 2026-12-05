package pl.hejtownik.android.messages

import androidx.compose.runtime.Immutable
import pl.hejtownik.android.feed.RelativeTimeStrings
import pl.hejtownik.android.feed.formatRelativeTime
import pl.hejtownik.android.nav.cleanUsernameOrNull
import pl.hejtownik.android.profile.hejtoImageOrNull
import pl.hejtownik.android.newpost.UploadFailure
import pl.hejtownik.core.model.AttachmentType
import pl.hejtownik.core.model.Conversation
import pl.hejtownik.core.model.ConversationMessage
import pl.hejtownik.core.model.ConversationStatus
import pl.hejtownik.core.model.ImageRef
import pl.hejtownik.core.model.MessageAttachment
import pl.hejtownik.core.model.counterpart
import pl.hejtownik.core.repo.MessagingProblem
import pl.hejtownik.designsystem.text.cleanExcerpt
import java.time.Instant as JavaInstant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.time.Instant

interface MessageStrings : RelativeTimeStrings {
    val dayToday: String
    val dayYesterday: String
    val unknownUser: String
    val noText: String
    val attachmentImage: String
    val attachmentVideo: String
    val attachmentOther: String

    fun minePrefix(excerpt: String): String
}

@Immutable
data class ConversationRowUi(
    val uuid: String,
    val name: String,
    val counterpart: String?,
    val avatarUrl: String?,
    val preview: String,
    val timeLabel: String,
    val unread: Boolean,
    val muted: Boolean,
) {
    override fun toString(): String = "ConversationRowUi(uuid=$uuid, unread=$unread)"
}

sealed interface ChatItem {
    val key: String
}

@Immutable
data class DayItem(override val key: String, val label: String) : ChatItem

enum class AttachmentKind { Image, Video, Other }

@Immutable
data class AttachmentUi(val kind: AttachmentKind, val url: String? = null, val fullUrl: String? = url, val localUri: String? = null) {
    override fun toString(): String = "AttachmentUi(kind=$kind)"
}

sealed interface BubbleState {
    data object Sent : BubbleState
    data object Sending : BubbleState
    data class Failed(val problem: MessagingProblem, val upload: UploadFailure? = null) : BubbleState
}

@Immutable
class BubbleItem(
    override val key: String,
    val uuid: String?,
    val mine: Boolean,
    val text: PreparedText,
    val time: String?,
    val attachments: List<AttachmentUi>,
    val state: BubbleState,
) : ChatItem {
    override fun toString(): String = "BubbleItem(key=$key)"
}

class MessageMapper(
    private val me: String,
    private val now: Instant,
    private val zone: ZoneId,
    private val strings: MessageStrings,
) {

    fun row(conversation: Conversation): ConversationRowUi {
        val other = conversation.counterpart(me)
        val clean = other?.username?.let(::cleanUsernameOrNull)
        val last = conversation.lastMessage
        val said = preview(last)
        val whenSaid = last?.createdAt ?: conversation.updatedAt
        return ConversationRowUi(
            uuid = conversation.uuid,
            name = clean ?: other?.username?.let { MessageText.inline(it, NAME_MAX_CHARS) }?.takeIf { it.isNotEmpty() } ?: strings.unknownUser,
            counterpart = clean,
            avatarUrl = other?.avatar?.bestFor(AVATAR_MIN_WIDTH)?.hejtoImageOrNull(),
            preview = if (last != null && isMine(last)) strings.minePrefix(said) else said,
            timeLabel = whenSaid?.let { formatRelativeTime(it, now, zone, strings) }.orEmpty(),
            unread = !conversation.isRead,
            muted = conversation.status == ConversationStatus.Blocked || conversation.status == ConversationStatus.Left,
        )
    }

    private fun preview(last: ConversationMessage?): String {
        if (last == null) return strings.noText
        val text = MessageText.inline(cleanExcerpt(last.excerpt?.takeIf { it.isNotBlank() } ?: last.content), PREVIEW_MAX_CHARS)
        if (text.isNotEmpty()) return text
        return when (last.attachments.firstOrNull()?.type) {
            AttachmentType.Image -> strings.attachmentImage
            AttachmentType.Video -> strings.attachmentVideo
            AttachmentType.Other -> strings.attachmentOther
            null -> strings.noText
        }
    }

    fun chat(messages: List<ConversationMessage>, pending: List<PendingMessage>, known: Map<String, ImageRef> = emptyMap()): List<ChatItem> {
        val sorted = messages.sortedWith(compareBy<ConversationMessage>({ it.createdAt ?: Epoch }, { it.uuid }))
        val items = ArrayList<ChatItem>(sorted.size + pending.size + 4)
        val today = now.localDate()
        var lastDay: LocalDate? = null
        for (message in sorted) {
            val created = message.createdAt
            if (created != null) {
                val day = created.localDate()
                if (day != lastDay) {
                    lastDay = day
                    items += DayItem(key = "day:$day", label = dayLabel(day, today))
                }
            }
            items += BubbleItem(
                key = message.uuid,
                uuid = message.uuid,
                mine = isMine(message),
                text = MessageText.prepare(message.content),
                time = created?.let { TimeFormat.format(it.toJava().atZone(zone)) },
                attachments = message.attachments.map { attachmentUi(it, known[it.uuid]) },
                state = BubbleState.Sent,
            )
        }
        for (message in pending) {
            items += BubbleItem(
                key = "pending:${message.localId}",
                uuid = null,
                mine = true,
                text = MessageText.prepare(message.text),
                time = null,
                attachments = message.images.map { AttachmentUi(AttachmentKind.Image, localUri = it.uri) },
                state = when (val state = message.state) {
                    PendingState.Sending -> BubbleState.Sending
                    is PendingState.Failed -> BubbleState.Failed(state.problem, state.upload)
                },
            )
        }
        return items
    }

    private fun attachmentUi(attachment: MessageAttachment, uploaded: ImageRef?): AttachmentUi {
        val kind = attachment.type.toKind()
        if (kind != AttachmentKind.Image) return AttachmentUi(kind)
        val image = if (attachment.urls.isNotEmpty()) attachment.asImage() else uploaded ?: attachment.asImage()
        val small = image.bestFor(THUMB_MIN_WIDTH)?.hejtoImageOrNull()
        return AttachmentUi(kind, url = small, fullUrl = image.largest()?.hejtoImageOrNull() ?: small)
    }

    fun isMine(message: ConversationMessage): Boolean = message.author?.username?.equals(me, ignoreCase = true) == true

    private fun dayLabel(day: LocalDate, today: LocalDate): String = when (day) {
        today -> strings.dayToday
        today.minusDays(1) -> strings.dayYesterday
        else -> DayFormat.format(day)
    }

    private fun Instant.toJava(): JavaInstant = JavaInstant.ofEpochMilli(toEpochMilliseconds())
    private fun Instant.localDate(): LocalDate = toJava().atZone(zone).toLocalDate()

    private fun AttachmentType.toKind(): AttachmentKind = when (this) {
        AttachmentType.Image -> AttachmentKind.Image
        AttachmentType.Video -> AttachmentKind.Video
        AttachmentType.Other -> AttachmentKind.Other
    }

    companion object {
        const val PREVIEW_MAX_CHARS = 120
        private const val THUMB_MIN_WIDTH = 500
        private const val NAME_MAX_CHARS = 40
        private const val AVATAR_MIN_WIDTH = 150
        private val Epoch = Instant.fromEpochMilliseconds(0)
        private val TimeFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)
        private val DayFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.forLanguageTag("pl"))
    }
}
