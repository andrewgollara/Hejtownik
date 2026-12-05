package pl.hejtownik.android.messages

import kotlinx.coroutines.CompletableDeferred
import pl.hejtownik.android.feed.RelativeTimeStrings
import pl.hejtownik.android.feed.TestRelativeTimeStrings
import pl.hejtownik.android.newpost.ImageReadResult
import pl.hejtownik.android.newpost.PickedImage
import pl.hejtownik.android.newpost.PickedImageReader
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.OffsetPage
import pl.hejtownik.core.model.AttachmentType
import pl.hejtownik.core.model.Conversation
import pl.hejtownik.core.model.ConversationMessage
import pl.hejtownik.core.model.ConversationParticipant
import pl.hejtownik.core.model.ConversationStatus
import pl.hejtownik.core.model.MessageAttachment
import pl.hejtownik.core.model.MessagingAccess
import pl.hejtownik.core.model.SentMessage
import pl.hejtownik.core.model.UploadedImage
import pl.hejtownik.core.model.UserSummary
import pl.hejtownik.core.repo.ConversationListStatus
import pl.hejtownik.core.repo.ConversationRepository
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

internal object TestMessageStrings : MessageStrings, RelativeTimeStrings by TestRelativeTimeStrings {
    override val dayToday = "Dzisiaj"
    override val dayYesterday = "Wczoraj"
    override val unknownUser = "Nieznany użytkownik"
    override val noText = "Brak treści"
    override val attachmentImage = "Zdjęcie"
    override val attachmentVideo = "Film"
    override val attachmentOther = "Załącznik"
    override fun minePrefix(excerpt: String) = "Ty: $excerpt"
}

internal class ScriptedImageReader : PickedImageReader {
    val answers = mutableMapOf<String, ImageReadResult>()
    val reads = mutableListOf<String>()

    override suspend fun read(uri: String): ImageReadResult {
        reads += uri
        return answers[uri] ?: ImageReadResult.Ok(PickedImage(bytes = ByteArray(3), filename = "${uri.substringAfterLast('/')}.jpg", mime = "image/jpeg"))
    }
}

internal class ScriptedImageUploader : ImageUploader {
    val failures = mutableMapOf<Int, ApiError>()
    val uploads = mutableListOf<String>()
    var urls: Map<String, String> = emptyMap()
    var gate: CompletableDeferred<Unit>? = null

    override suspend fun upload(bytes: ByteArray, filename: String, mime: String): ApiResult<UploadedImage> {
        uploads += filename
        gate?.await()
        val call = uploads.size
        failures[call]?.let { return ApiResult.Err(it) }
        return ApiResult.Ok(UploadedImage(uuid = "up-$call", type = "image", urls = urls))
    }
}

internal class TestClock(var current: Instant = Instant.parse("2026-11-17T12:00:00+01:00")) : Clock {
    override fun now(): Instant = current
    fun advance(by: kotlin.time.Duration) {
        current += by
    }
}

internal fun person(name: String) = UserSummary(username = name)

internal fun message(
    uuid: String,
    author: String = "anna_test",
    content: String = "tekst $uuid",
    createdAt: Instant? = Instant.parse("2026-11-17T11:00:00+01:00"),
    excerpt: String? = null,
    attachments: List<MessageAttachment> = emptyList(),
) = ConversationMessage(uuid = uuid, author = person(author), content = content, excerpt = excerpt, attachments = attachments, createdAt = createdAt)

internal fun image(uuid: String = "att-1") = MessageAttachment(AttachmentType.Image, uuid)

internal fun conversation(
    uuid: String,
    with: String = "anna_test",
    me: String = "kasia",
    isRead: Boolean = true,
    status: ConversationStatus = ConversationStatus.Active,
    last: ConversationMessage? = message("m-$uuid", author = with),
) = Conversation(
    uuid = uuid,
    status = status,
    isRead = isRead,
    participants = listOf(ConversationParticipant(person(me)), ConversationParticipant(person(with))),
    lastMessage = last,
    createdAt = Instant.parse("2026-11-01T10:00:00+01:00"),
    updatedAt = last?.createdAt,
)

internal class FakeConversationRepository(private val clock: Clock = TestClock(), private val me: String = "kasia") : ConversationRepository {
    val active = mutableListOf<Conversation>()
    val archived = mutableListOf<Conversation>()
    val threads = mutableMapOf<String, MutableList<ConversationMessage>>()
    val details = mutableMapOf<String, Conversation>()
    val calls = mutableListOf<String>()
    val sentTexts = mutableListOf<String>()

    val sentAttachments = mutableListOf<List<String>>()

    var access: ApiResult<MessagingAccess> = ApiResult.Ok(MessagingAccess.Verified)
    var listFailure: ApiError? = null
    var messagesFailure: ApiError? = null
    var detailsFailure: ApiError? = null
    var sendFailure: ApiError? = null
    var startResult: ApiResult<String> = ApiResult.Ok("new-conversation")
    var archiveResult: ApiResult<Unit> = ApiResult.Ok(Unit)
    var deleteResult: ApiResult<Unit> = ApiResult.Ok(Unit)
    var deleteMessageResult: ApiResult<Unit> = ApiResult.Ok(Unit)
    var listGate: CompletableDeferred<Unit>? = null
    var sendGate: CompletableDeferred<Unit>? = null
    var accessGate: CompletableDeferred<Unit>? = null
    var messagesGate: CompletableDeferred<Unit>? = null

    var storeEvenWhenSendFails = false

    var ignoreQuery = false
    var archiveGate: CompletableDeferred<Unit>? = null
    private var nextMessage = 1

    override suspend fun list(status: ConversationListStatus, query: String?, offset: Int, pageSize: Int): ApiResult<OffsetPage<Conversation>> {
        calls += "list:${status.name.lowercase()}:${query.orEmpty()}:$offset"
        listGate?.await()
        listFailure?.let { return ApiResult.Err(it) }
        val all = (if (status == ConversationListStatus.Active) active else archived)
            .filter { query == null || ignoreQuery || it.participants.any { p -> p.user?.username?.contains(query, ignoreCase = true) == true } }
        return ApiResult.Ok(OffsetPage(offset, pageSize, all.size, all.drop(offset).take(pageSize)))
    }

    override suspend fun details(uuid: String, markAsRead: Boolean): ApiResult<Conversation> {
        calls += "details:$uuid:markAsRead=$markAsRead"
        detailsFailure?.let { return ApiResult.Err(it) }
        val found = details[uuid] ?: (active + archived).firstOrNull { it.uuid == uuid }
        return found?.let { ApiResult.Ok(it) } ?: ApiResult.Err(ApiError.NotFound)
    }

    override suspend fun messages(uuid: String, offset: Int, pageSize: Int): ApiResult<OffsetPage<ConversationMessage>> {
        calls += "messages:$uuid:$offset"
        messagesGate?.await()
        messagesFailure?.let { return ApiResult.Err(it) }
        val all = threads[uuid] ?: return ApiResult.Err(ApiError.NotFound)
        return ApiResult.Ok(OffsetPage(offset, pageSize, all.size, all.drop(offset).take(pageSize)))
    }

    override suspend fun start(username: String): ApiResult<String> {
        calls += "start:$username"
        return startResult
    }

    override suspend fun send(uuid: String, content: String, attachmentUuids: List<String>): ApiResult<SentMessage> {
        calls += "send:$uuid"
        sentTexts += content
        sentAttachments += attachmentUuids
        sendGate?.await()
        val failure = sendFailure
        if (failure == null || storeEvenWhenSendFails) {
            val id = "sent-${nextMessage++}"
            threads.getOrPut(uuid) { mutableListOf() }.add(0, message(id, author = me, content = content.trim(), createdAt = clock.now(), attachments = attachmentUuids.map { image(it) }))
        }
        return if (failure != null) ApiResult.Err(failure) else ApiResult.Ok(SentMessage("sent-${nextMessage - 1}"))
    }

    override suspend fun markRead(uuid: String): ApiResult<Unit> {
        calls += "markRead:$uuid"
        return ApiResult.Ok(Unit)
    }

    override suspend fun checkAccess(): ApiResult<MessagingAccess> {
        calls += "checkAccess"
        accessGate?.await()
        return access
    }

    override suspend fun archive(uuid: String): ApiResult<Unit> {
        calls += "archive:$uuid"
        archiveGate?.await()
        if (archiveResult is ApiResult.Ok) {
            active.firstOrNull { it.uuid == uuid }?.let {
                active.remove(it)
                archived.add(0, it.copy(status = ConversationStatus.Archived))
            }
        }
        return archiveResult
    }

    override suspend fun unarchive(uuid: String): ApiResult<Unit> {
        calls += "unarchive:$uuid"
        if (archiveResult is ApiResult.Ok) {
            archived.firstOrNull { it.uuid == uuid }?.let {
                archived.remove(it)
                active.add(0, it.copy(status = ConversationStatus.Active))
            }
        }
        return archiveResult
    }

    override suspend fun delete(uuid: String): ApiResult<Unit> {
        calls += "delete:$uuid"
        if (deleteResult is ApiResult.Ok) {
            active.removeAll { it.uuid == uuid }
            archived.removeAll { it.uuid == uuid }
        }
        return deleteResult
    }

    override suspend fun deleteMessage(conversationUuid: String, messageUuid: String): ApiResult<Unit> {
        calls += "deleteMessage:$conversationUuid:$messageUuid"
        if (deleteMessageResult is ApiResult.Ok) threads[conversationUuid]?.removeAll { it.uuid == messageUuid }
        return deleteMessageResult
    }

    fun receive(conversation: String, uuid: String, from: String = "anna_test", at: Instant = clock.now() + 1.minutes, content: String = "tekst $uuid") {
        threads.getOrPut(conversation) { mutableListOf() }.add(0, message(uuid, author = from, content = content, createdAt = at))
    }
}
