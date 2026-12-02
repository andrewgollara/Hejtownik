package pl.hejtownik.core.repo

import io.ktor.http.HttpMethod
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.map
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.AuthMode
import pl.hejtownik.core.api.HejtoApi
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.model.Tag

interface TagRepository {

    suspend fun tags(query: String? = null, page: Int = 1, pageSize: Int = 20): ApiResult<Page<Tag>>

    suspend fun tag(name: String): ApiResult<Tag>

    suspend fun followedTags(page: Int = 1, pageSize: Int = 50): ApiResult<Page<Tag>>

    suspend fun blockedTags(page: Int = 1, pageSize: Int = 50): ApiResult<Page<Tag>>

    suspend fun tagSuggestions(title: String?, content: String?, limit: Int = 5): ApiResult<List<String>>

    suspend fun follow(name: String): ApiResult<Unit>

    suspend fun unfollow(name: String): ApiResult<Unit>

    suspend fun block(name: String): ApiResult<Unit>

    suspend fun unblock(name: String): ApiResult<Unit>
}

internal class HejtoTagRepository(private val api: HejtoApi) : TagRepository {

    override suspend fun tags(query: String?, page: Int, pageSize: Int): ApiResult<Page<Tag>> {
        val params = buildList {
            query?.trim()?.takeIf { it.isNotEmpty() }?.let { add("query" to escapeSearchWildcards(it)) }
            add("page" to page.coerceAtLeast(1).toString())
            add("limit" to snapPageSize(pageSize).toString())
        }
        return api.getPage("/tags", params, Tag.serializer(), AuthMode.IfAvailable)
    }

    override suspend fun followedTags(page: Int, pageSize: Int): ApiResult<Page<Tag>> = viewerTags("followed", page, pageSize)

    override suspend fun blockedTags(page: Int, pageSize: Int): ApiResult<Page<Tag>> = viewerTags("blocked", page, pageSize)

    private suspend fun viewerTags(filter: String, page: Int, pageSize: Int): ApiResult<Page<Tag>> {
        val params = listOf(filter to "1", "page" to page.coerceAtLeast(1).toString(), "limit" to snapPageSize(pageSize).toString())
        return api.getPage("/tags", params, Tag.serializer(), AuthMode.Required)
    }

    override suspend fun tag(name: String): ApiResult<Tag> {
        val path = apiPath("tags", cleanTagName(name)) ?: return PATH_REJECTED
        return api.get(path, deserializer = Tag.serializer(), authMode = AuthMode.IfAvailable)
    }

    override suspend fun tagSuggestions(title: String?, content: String?, limit: Int): ApiResult<List<String>> {
        val cleanTitle = title?.trim().orEmpty()
        val cleanContent = content?.trim().orEmpty()
        if (cleanTitle.isEmpty() && cleanContent.isEmpty()) return ApiResult.Err(ApiError.Validation("there is no text to suggest tags for"))
        val count = limit.coerceIn(1, MAX_TAG_SUGGESTIONS)
        val body = buildJsonObject {
            if (cleanTitle.isNotEmpty()) put("title", cleanTitle)
            if (cleanContent.isNotEmpty()) put("content", cleanContent)
        }
        return api.call(
            HttpMethod.Post,
            "/posts/tag-suggestions",
            query = listOf("limit" to count.toString()),
            jsonBody = body,
            authMode = AuthMode.Required,
            deserializer = JsonElement.serializer(),
        ).map { answer -> suggestedTagNames(answer).take(count) }
    }

    override suspend fun follow(name: String) = api.write(HttpMethod.Post, "tags", cleanTagName(name), "follows")

    override suspend fun unfollow(name: String) = api.write(HttpMethod.Delete, "tags", cleanTagName(name), "follows")

    override suspend fun block(name: String) = api.write(HttpMethod.Post, "tags", cleanTagName(name), "blocks")

    override suspend fun unblock(name: String) = api.write(HttpMethod.Delete, "tags", cleanTagName(name), "blocks")
}

const val MAX_TAG_SUGGESTIONS: Int = 10

private val TagNameKeys = listOf("name", "tag", "label", "title")
private val WrapperKeys = listOf("tags", "items", "_embedded", "suggestions", "data")
private const val MAX_SUGGESTED_TAG_LENGTH = 60

private fun suggestedTagNames(answer: JsonElement): List<String> =
    collectNames(answer, depth = 0).mapNotNull { raw ->
        cleanTagName(raw).takeIf { it.isNotEmpty() && it.length <= MAX_SUGGESTED_TAG_LENGTH && it.all { c -> c.isLetterOrDigit() || c == '_' } }
    }.distinctBy { it.lowercase() }

private fun collectNames(element: JsonElement, depth: Int): List<String> {
    if (depth > 4) return emptyList()
    return when (element) {
        is JsonArray -> element.flatMap { item ->
            when (item) {
                is JsonPrimitive -> listOfNotNull(item.contentOrNull?.takeIf { item.isString })
                is JsonObject -> nameOf(item)?.let(::listOf) ?: collectNames(item, depth + 1)
                else -> emptyList()
            }
        }
        is JsonObject -> {
            val wrapped = WrapperKeys.firstNotNullOfOrNull { key -> element[key]?.takeIf { it !is JsonPrimitive } }
            when {
                wrapped != null -> collectNames(wrapped, depth + 1)

                element.isNotEmpty() && element.keys.all { it.toIntOrNull() != null } ->
                    collectNames(JsonArray(element.entries.sortedBy { it.key.toInt() }.map { it.value }), depth + 1)
                else -> emptyList()
            }
        }
        else -> emptyList()
    }
}

private fun nameOf(item: JsonObject): String? =
    TagNameKeys.firstNotNullOfOrNull { key -> (item[key] as? JsonPrimitive)?.takeIf { it.isString }?.content }
