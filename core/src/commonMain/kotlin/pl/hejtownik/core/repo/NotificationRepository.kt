package pl.hejtownik.core.repo

import io.ktor.http.HttpMethod
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.AuthMode
import pl.hejtownik.core.api.HejtoApi
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.model.Notification
import pl.hejtownik.core.model.NotificationRawSerializer
import pl.hejtownik.core.model.PostNotification

enum class NotificationScope(internal val wire: String) {
    My("my"),
    Followed("followed"),
}

interface NotificationRepository {

    suspend fun list(
        page: Int = 1,
        scope: NotificationScope = NotificationScope.My,
        pageSize: Int = 20,
        refreshOn401: Boolean = true,
    ): ApiResult<Page<Notification>>

    suspend fun forPost(
        slug: String,
        status: String = "new",
        page: Int = 1,
        pageSize: Int = 20,
    ): ApiResult<Page<PostNotification>>

    suspend fun markAllRead(): ApiResult<Unit>

    suspend fun markRead(uuids: List<String>): ApiResult<Int?>

    suspend fun markPostRead(slug: String, scopePostOnly: Boolean = false): ApiResult<Int?>
}

internal class HejtoNotificationRepository(private val api: HejtoApi) : NotificationRepository {

    override suspend fun list(page: Int, scope: NotificationScope, pageSize: Int, refreshOn401: Boolean): ApiResult<Page<Notification>> {
        val query = listOf(
            "type" to scope.wire,
            "page" to page.coerceAtLeast(1).toString(),
            "limit" to snapPageSize(pageSize).toString(),
        )
        return api.getPage("/account/notifications", query, NotificationRawSerializer, AuthMode.Required, refreshOn401)
    }

    override suspend fun forPost(slug: String, status: String, page: Int, pageSize: Int): ApiResult<Page<PostNotification>> {
        val path = apiPath("account", "notifications", "posts", slug.trim()) ?: return PATH_REJECTED
        val query = listOf(
            "status" to status,
            "page" to page.coerceAtLeast(1).toString(),
            "limit" to snapPageSize(pageSize).toString(),
        )
        return api.getPage(path, query, PostNotification.serializer(), AuthMode.Required)
    }

    override suspend fun markAllRead() = api.write(HttpMethod.Put, "account", "notifications", "all", "read")

    override suspend fun markRead(uuids: List<String>): ApiResult<Int?> {
        val clean = uuids.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (clean.isEmpty()) return ApiResult.Ok(null)
        val body = buildJsonObject { put("notifications", JsonArray(clean.map(::JsonPrimitive))) }
        return putRead(body)
    }

    override suspend fun markPostRead(slug: String, scopePostOnly: Boolean): ApiResult<Int?> {
        if (slug.isBlank()) return PATH_REJECTED
        val body = buildJsonObject {
            put("post", slug.trim())
            if (scopePostOnly) put("scope", "post")
        }
        return putRead(body)
    }

    private suspend fun putRead(body: JsonObject): ApiResult<Int?> =
        when (val result = api.call(HttpMethod.Put, READ_PATH, jsonBody = body, authMode = AuthMode.Required, deserializer = JsonElement.serializer())) {
            is ApiResult.Ok -> ApiResult.Ok(((result.value as? JsonObject)?.get("marked") as? JsonPrimitive)?.intOrNull)

            is ApiResult.Err -> if (result.error is ApiError.Decoding) ApiResult.Ok(null) else result
        }

    private companion object {
        const val READ_PATH = "/account/notifications/read"
    }
}
