@file:OptIn(ExperimentalTime::class)

package pl.hejtownik.core.repo

import io.ktor.http.HttpMethod
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiReply
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.AuthMode
import pl.hejtownik.core.api.HejtoApi
import pl.hejtownik.core.api.HejtoJson
import pl.hejtownik.core.api.OffsetPage
import pl.hejtownik.core.model.Conversation
import pl.hejtownik.core.model.ConversationMessage
import pl.hejtownik.core.model.MessagingAccess
import pl.hejtownik.core.model.SentMessage
import pl.hejtownik.core.model.pathOnly
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

enum class ConversationListStatus(internal val wire: String) {
    Active("active"),
    Archived("archived"),
}

interface ConversationRepository {

    suspend fun list(
        status: ConversationListStatus = ConversationListStatus.Active,
        query: String? = null,
        offset: Int = 0,
        pageSize: Int = 20,
    ): ApiResult<OffsetPage<Conversation>>

    suspend fun details(uuid: String, markAsRead: Boolean): ApiResult<Conversation>

    suspend fun messages(uuid: String, offset: Int = 0, pageSize: Int = 20): ApiResult<OffsetPage<ConversationMessage>>

    suspend fun start(username: String): ApiResult<String>

    suspend fun send(uuid: String, content: String, attachmentUuids: List<String> = emptyList()): ApiResult<SentMessage>

    suspend fun markRead(uuid: String): ApiResult<Unit>

    suspend fun checkAccess(): ApiResult<MessagingAccess>

    suspend fun archive(uuid: String): ApiResult<Unit>

    suspend fun unarchive(uuid: String): ApiResult<Unit>

    suspend fun delete(uuid: String): ApiResult<Unit>

    suspend fun deleteMessage(conversationUuid: String, messageUuid: String): ApiResult<Unit>
}

internal class HejtoConversationRepository(
    private val api: HejtoApi,
    private val clock: Clock = Clock.System,
) : ConversationRepository {

    override suspend fun list(status: ConversationListStatus, query: String?, offset: Int, pageSize: Int): ApiResult<OffsetPage<Conversation>> {
        val parameters = buildList {
            add("offset" to offset.coerceAtLeast(0).toString())
            add("limit" to snapPageSize(pageSize).toString())
            add("status" to status.wire)
            add("orderBy" to "lm.createdAt")
            add("orderDir" to "desc")
            query?.trim()?.takeIf { it.isNotEmpty() }?.let { add("query" to it) }
        }
        return api.get(CONVERSATIONS, parameters, OffsetPage.serializer(Conversation.serializer()), AuthMode.Required)
    }

    override suspend fun details(uuid: String, markAsRead: Boolean): ApiResult<Conversation> {
        val path = conversationPath(uuid) ?: return PATH_REJECTED
        return api.get(path, listOf("markAsRead" to if (markAsRead) "1" else "0"), pathOnly(Conversation.serializer()), AuthMode.Required)
    }

    override suspend fun messages(uuid: String, offset: Int, pageSize: Int): ApiResult<OffsetPage<ConversationMessage>> {
        val path = conversationPath(uuid, "messages") ?: return PATH_REJECTED
        val parameters = listOf(
            "offset" to offset.coerceAtLeast(0).toString(),
            "limit" to snapPageSize(pageSize).toString(),
            "orderBy" to "m.createdAt",
            "orderDir" to "desc",
        )
        return api.get(path, parameters, OffsetPage.serializer(ConversationMessage.serializer()), AuthMode.Required)
    }

    override suspend fun start(username: String): ApiResult<String> {
        val name = cleanUsernameOrNull(username) ?: return ApiResult.Err(ApiError.Validation("the username is not valid"))
        val body = buildJsonObject {
            put("participants", JsonArray(listOf(buildJsonObject { put("username", name) })))
        }
        return when (val reply = api.callForReply(HttpMethod.Post, CONVERSATIONS, jsonBody = body, authMode = AuthMode.Required)) {
            is ApiResult.Err -> reply
            is ApiResult.Ok -> {
                val uuid = reply.value.uuidFromBody() ?: reply.value.location?.lastUuidAfter("conversations")
                if (uuid == null) ApiResult.Err(ApiError.Validation("the server did not say which conversation was started")) else ApiResult.Ok(uuid)
            }
        }
    }

    override suspend fun send(uuid: String, content: String, attachmentUuids: List<String>): ApiResult<SentMessage> {
        val path = conversationPath(uuid, "messages") ?: return PATH_REJECTED
        val text = content.trim()
        if (text.isEmpty() && attachmentUuids.isEmpty()) return ApiResult.Err(ApiError.Validation("the message is empty"))
        if (attachmentUuids.size > MAX_ATTACHMENTS) return ApiResult.Err(ApiError.Validation("too many pictures"))
        if (!attachmentUuids.all(::isId)) return ApiResult.Err(ApiError.Validation("the picture is not valid"))
        val body = buildJsonObject {
            put("content", text)
            put("attachments", imagesJson(attachmentUuids))
        }
        return when (val reply = api.callForReply(HttpMethod.Post, path, jsonBody = body, authMode = AuthMode.Required)) {
            is ApiResult.Err -> reply
            is ApiResult.Ok -> ApiResult.Ok(SentMessage(reply.value.uuidFromBody() ?: reply.value.location?.lastUuidAfter("messages")))
        }
    }

    override suspend fun markRead(uuid: String): ApiResult<Unit> {
        val path = conversationPath(uuid) ?: return PATH_REJECTED
        return api.callNoContent(HttpMethod.Get, path, listOf("markAsRead" to "1"), authMode = AuthMode.Required)
    }

    override suspend fun checkAccess(): ApiResult<MessagingAccess> {

        val account = api.callNoContent(HttpMethod.Get, "/account", authMode = AuthMode.Required)
        if (account is ApiResult.Err) return account
        val probe = api.callNoContent(HttpMethod.Get, CONVERSATIONS, listOf("limit" to "5"), authMode = AuthMode.Required, refreshOn401 = false)
        return when (probe) {
            is ApiResult.Ok -> ApiResult.Ok(MessagingAccess.Verified)
            is ApiResult.Err -> when (probe.error) {
                ApiError.Unauthorized, ApiError.Forbidden -> {

                    when (val confirmation = api.callNoContent(HttpMethod.Get, "/account", authMode = AuthMode.Required)) {
                        is ApiResult.Err -> confirmation
                        is ApiResult.Ok -> ApiResult.Ok(MessagingAccess.NoAccess(clock.now()))
                    }
                }
                else -> probe
            }
        }
    }

    override suspend fun archive(uuid: String): ApiResult<Unit> = write(HttpMethod.Put, uuid, "archived")

    override suspend fun unarchive(uuid: String): ApiResult<Unit> = write(HttpMethod.Put, uuid, "active")

    override suspend fun delete(uuid: String): ApiResult<Unit> = write(HttpMethod.Delete, uuid)

    override suspend fun deleteMessage(conversationUuid: String, messageUuid: String): ApiResult<Unit> {
        if (!isId(messageUuid)) return PATH_REJECTED
        return write(HttpMethod.Delete, conversationUuid, "messages", messageUuid)
    }

    private suspend fun write(method: HttpMethod, uuid: String, vararg rest: String): ApiResult<Unit> {
        val path = conversationPath(uuid, *rest) ?: return PATH_REJECTED
        return api.callNoContent(method, path, authMode = AuthMode.Required)
    }

    private fun conversationPath(uuid: String, vararg rest: String): String? =
        if (isId(uuid)) apiPath("conversations", uuid, *rest) else null

    private fun ApiReply.uuidFromBody(): String? {
        val text = body?.trim()?.takeIf { it.startsWith("{") } ?: return null
        val obj = try {
            HejtoJson.default.parseToJsonElement(text) as? JsonObject
        } catch (e: SerializationException) {
            null
        } catch (e: IllegalArgumentException) {
            null
        }
        return ((obj?.get("uuid") as? JsonPrimitive)?.takeIf { it.isString })?.content?.takeIf(::isId)
    }

    private fun String.lastUuidAfter(parent: String): String? {
        val path = substringBefore('#').substringBefore('?').let { if ("://" in it) "/" + it.substringAfter("://").substringAfter('/', "") else it }
        val segments = path.split('/').filter { it.isNotEmpty() }
        if (segments.size < 2 || segments[segments.size - 2] != parent) return null
        return segments.last().takeIf(::isId)
    }

    private companion object {
        const val CONVERSATIONS = "/conversations"
        const val MAX_ATTACHMENTS = 4
        val ID_RULE = Regex("^[A-Za-z0-9-]{1,64}$")

        fun isId(text: String): Boolean = ID_RULE.matches(text)
    }
}
