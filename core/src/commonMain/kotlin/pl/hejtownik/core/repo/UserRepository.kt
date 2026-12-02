package pl.hejtownik.core.repo

import io.ktor.http.HttpMethod
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.AuthMode
import pl.hejtownik.core.api.HejtoApi
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.api.map
import pl.hejtownik.core.model.Account
import pl.hejtownik.core.model.BlockEntry
import pl.hejtownik.core.model.UserBan
import pl.hejtownik.core.model.UserProfile
import pl.hejtownik.core.model.UserStats
import pl.hejtownik.core.model.UserWarning

interface UserRepository {

    suspend fun user(username: String): ApiResult<UserProfile>

    suspend fun stats(username: String): ApiResult<List<UserStats>>

    suspend fun search(query: String, page: Int = 1, pageSize: Int = 20): ApiResult<Page<UserProfile>>

    suspend fun users(
        sort: UserSort = UserSort.Followers,
        ascending: Boolean = false,
        query: String? = null,
        page: Int = 1,
        pageSize: Int = 20,
    ): ApiResult<Page<UserProfile>>

    suspend fun follow(username: String): ApiResult<Unit>

    suspend fun unfollow(username: String): ApiResult<Unit>

    suspend fun block(username: String): ApiResult<Unit>

    suspend fun unblock(username: String): ApiResult<Unit>

    suspend fun saveNote(username: String, content: String, hasNote: Boolean): ApiResult<Unit>

    suspend fun deleteNote(username: String): ApiResult<Unit>

    suspend fun blockedUsers(username: String, page: Int = 1, pageSize: Int = 20): ApiResult<Page<BlockEntry>>

    suspend fun me(): ApiResult<Account>

    suspend fun warnings(page: Int = 1, pageSize: Int = 20): ApiResult<Page<UserWarning>>

    suspend fun warning(uuid: String): ApiResult<UserWarning>

    suspend fun bans(username: String, page: Int = 1, pageSize: Int = 20): ApiResult<Page<UserBan>>
}

internal class HejtoUserRepository(private val api: HejtoApi) : UserRepository {

    override suspend fun user(username: String): ApiResult<UserProfile> {
        val path = apiPath("users", username) ?: return PATH_REJECTED
        return api.get(path, deserializer = UserProfile.serializer(), authMode = AuthMode.IfAvailable)
    }

    override suspend fun stats(username: String): ApiResult<List<UserStats>> {
        val path = apiPath("users", username, "stats") ?: return PATH_REJECTED
        return api.getPage(path, itemDeserializer = UserStats.serializer(), authMode = AuthMode.Required).map { it.items }
    }

    override suspend fun search(query: String, page: Int, pageSize: Int): ApiResult<Page<UserProfile>> {
        val text = query.trim()
        if (text.isEmpty()) return ApiResult.Err(ApiError.Validation("the search query is blank"))
        val parameters = listOf(
            "query" to escapeSearchWildcards(text),
            "page" to page.coerceAtLeast(1).toString(),
            "limit" to pageSize.coerceIn(1, SEARCH_MAX_PAGE_SIZE).toString(),
        )
        return api.getPage("/users", parameters, UserProfile.serializer(), AuthMode.IfAvailable)
    }

    override suspend fun users(sort: UserSort, ascending: Boolean, query: String?, page: Int, pageSize: Int): ApiResult<Page<UserProfile>> {
        val parameters = buildList {
            add("orderBy" to sort.wire)
            add("orderDir" to if (ascending) "asc" else "desc")
            query?.trim()?.takeIf { it.isNotEmpty() }?.let { add("query" to escapeSearchWildcards(it)) }
            add("page" to page.coerceAtLeast(1).toString())
            add("limit" to pageSize.coerceIn(1, SEARCH_MAX_PAGE_SIZE).toString())
        }
        return api.getPage("/users", parameters, UserProfile.serializer(), AuthMode.IfAvailable)
    }

    override suspend fun follow(username: String) = api.write(HttpMethod.Post, "users", username, "follows")

    override suspend fun unfollow(username: String) = api.write(HttpMethod.Delete, "users", username, "follows")

    override suspend fun block(username: String) = api.write(HttpMethod.Post, "users", username, "blocks")

    override suspend fun unblock(username: String) = api.write(HttpMethod.Delete, "users", username, "blocks")

    override suspend fun saveNote(username: String, content: String, hasNote: Boolean): ApiResult<Unit> {
        val path = apiPath("users", username, "notes") ?: return PATH_REJECTED
        val text = content.trim()
        if (text.isEmpty()) return ApiResult.Err(ApiError.Validation("the note is blank"))
        if (text.length > USER_NOTE_MAX_LENGTH) return ApiResult.Err(ApiError.Validation("the note is longer than $USER_NOTE_MAX_LENGTH characters"))
        val body = JsonObject(mapOf("content" to JsonPrimitive(text)))
        suspend fun send(method: HttpMethod) = api.callNoContent(method, path, jsonBody = body, authMode = AuthMode.Required)
        val first = if (hasNote) HttpMethod.Put else HttpMethod.Post
        val answer = send(first)
        val error = (answer as? ApiResult.Err)?.error
        return when {
            first == HttpMethod.Post && error == ApiError.Conflict -> send(HttpMethod.Put)
            first == HttpMethod.Put && error == ApiError.NotFound -> send(HttpMethod.Post)
            else -> answer
        }
    }

    override suspend fun deleteNote(username: String) = api.write(HttpMethod.Delete, "users", username, "notes")

    override suspend fun blockedUsers(username: String, page: Int, pageSize: Int): ApiResult<Page<BlockEntry>> {
        val path = apiPath("users", username, "blocks") ?: return PATH_REJECTED
        val parameters = listOf("page" to page.coerceAtLeast(1).toString(), "limit" to snapPageSize(pageSize).toString())
        return api.getPage(path, parameters, BlockEntry.serializer(), AuthMode.Required)
    }

    override suspend fun me(): ApiResult<Account> =
        api.get("/account", deserializer = Account.serializer(), authMode = AuthMode.Required)

    override suspend fun warnings(page: Int, pageSize: Int): ApiResult<Page<UserWarning>> {
        val parameters = listOf("page" to page.coerceAtLeast(1).toString(), "limit" to snapPageSize(pageSize).toString())
        return api.getPage("/account/warnings", parameters, UserWarning.serializer(), AuthMode.Required)
    }

    override suspend fun warning(uuid: String): ApiResult<UserWarning> {
        val path = apiPath("account", "warnings", uuid.trim()) ?: return PATH_REJECTED
        return api.get(path, deserializer = UserWarning.serializer(), authMode = AuthMode.Required)
    }

    override suspend fun bans(username: String, page: Int, pageSize: Int): ApiResult<Page<UserBan>> {
        val path = apiPath("users", username, "bans") ?: return PATH_REJECTED
        val parameters = listOf("page" to page.coerceAtLeast(1).toString(), "limit" to snapPageSize(pageSize).toString())
        return api.getPage(path, parameters, UserBan.serializer(), AuthMode.IfAvailable)
    }
}

const val USER_NOTE_MAX_LENGTH: Int = 1000

const val SEARCH_MAX_PAGE_SIZE: Int = 50

enum class UserSort(internal val wire: String) {

    Followers("u.numFollows"),

    Name("u.username"),
}
