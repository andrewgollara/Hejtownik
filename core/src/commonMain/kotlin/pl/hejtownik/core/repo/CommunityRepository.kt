package pl.hejtownik.core.repo

import io.ktor.http.HttpMethod
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.Embedded
import pl.hejtownik.core.api.AuthMode
import pl.hejtownik.core.api.HejtoApi
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.model.Community
import pl.hejtownik.core.model.CommunityCategory
import pl.hejtownik.core.model.CommunityMember

interface CommunityRepository {

    suspend fun communities(
        query: String? = null,
        category: String? = null,
        onlyJoined: Boolean = false,
        page: Int = 1,
        pageSize: Int = 20,
        sort: CommunitySort? = null,
    ): ApiResult<Page<Community>>

    suspend fun community(slug: String): ApiResult<Community>

    suspend fun join(slug: String): ApiResult<Unit>

    suspend fun leave(slug: String): ApiResult<Unit>

    suspend fun members(slug: String, page: Int = 1, pageSize: Int = 25): ApiResult<Page<CommunityMember>>

    suspend fun categories(): ApiResult<List<CommunityCategory>>
}

enum class CommunitySort(internal val orderBy: String, internal val orderDir: String) {

    MostPosts("numPosts", "desc"),
    MostMembers("numMembers", "desc"),

    Name("c.name", "asc"),
}

internal class HejtoCommunityRepository(private val api: HejtoApi) : CommunityRepository {

    override suspend fun communities(
        query: String?,
        category: String?,
        onlyJoined: Boolean,
        page: Int,
        pageSize: Int,
        sort: CommunitySort?,
    ): ApiResult<Page<Community>> {
        val params = buildList {
            query?.trim()?.takeIf { it.isNotEmpty() }?.let { add("query" to escapeSearchWildcards(it)) }
            category?.trim()?.takeIf { it.isNotEmpty() }?.let { add("category" to it) }
            if (onlyJoined) add("belonged" to "1")
            sort?.let {
                add("orderBy" to it.orderBy)
                add("orderDir" to it.orderDir)
            }
            add("page" to page.coerceAtLeast(1).toString())
            add("limit" to snapPageSize(pageSize).toString())
        }
        return api.getPage("/communities", params, Community.serializer(), AuthMode.IfAvailable)
    }

    override suspend fun community(slug: String): ApiResult<Community> {
        val path = apiPath("communities", slug.trim()) ?: return PATH_REJECTED
        return api.get(path, deserializer = Community.serializer(), authMode = AuthMode.IfAvailable)
    }

    override suspend fun join(slug: String) = api.write(HttpMethod.Post, "communities", slug.trim(), "members")

    override suspend fun leave(slug: String) = api.write(HttpMethod.Delete, "communities", slug.trim(), "members")

    override suspend fun members(slug: String, page: Int, pageSize: Int): ApiResult<Page<CommunityMember>> {
        val path = apiPath("communities", slug.trim(), "members") ?: return PATH_REJECTED
        val limit = MEMBER_PAGE_SIZES.firstOrNull { it >= pageSize } ?: MEMBER_PAGE_SIZES.last()
        val result = api.getPage(path, listOf("page" to page.coerceAtLeast(1).toString(), "limit" to limit.toString()), CommunityMember.serializer(), AuthMode.IfAvailable)
        return when (result) {
            is ApiResult.Ok -> ApiResult.Ok(result.value.copy(embedded = Embedded(result.value.items.filter { it.user != null })))
            is ApiResult.Err -> result
        }
    }

    override suspend fun categories(): ApiResult<List<CommunityCategory>> {
        val result = api.getPage("/community-categories", listOf("page" to "1", "limit" to "50"), CommunityCategory.serializer(), AuthMode.IfAvailable)
        return when (result) {
            is ApiResult.Ok -> ApiResult.Ok(result.value.items)
            is ApiResult.Err -> result
        }
    }
}

private val MEMBER_PAGE_SIZES = listOf(5, 10, 25, 50)
