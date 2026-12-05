package pl.hejtownik.core.repo

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import pl.hejtownik.core.api.AuthMode
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.HejtoApi
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.model.LenientIsoInstantSerializer
import pl.hejtownik.core.model.UserSummary
import kotlin.time.Instant

@Serializable
data class Reaction(
    val author: UserSummary,
    @Serializable(with = LenientIsoInstantSerializer::class)
    @SerialName("created_at")
    val createdAt: Instant? = null,
)

interface ReactionRepository {

    suspend fun postReactions(slug: String, page: Int = 1): ApiResult<Page<Reaction>>

    suspend fun commentReactions(slug: String, commentUuid: String, page: Int = 1): ApiResult<Page<Reaction>>
}

internal class HejtoReactionRepository(private val api: HejtoApi) : ReactionRepository {

    override suspend fun postReactions(slug: String, page: Int): ApiResult<Page<Reaction>> =
        read(apiPath("posts", slug, "likes"), page)

    override suspend fun commentReactions(slug: String, commentUuid: String, page: Int): ApiResult<Page<Reaction>> =
        read(apiPath("posts", slug, "comments", commentUuid, "likes"), page)

    private suspend fun read(path: String?, page: Int): ApiResult<Page<Reaction>> {
        if (path == null) return PATH_REJECTED
        val query = listOf("page" to page.coerceAtLeast(1).toString(), "limit" to PAGE_SIZE.toString())
        return api.getPage(path, query, Reaction.serializer(), AuthMode.IfAvailable)
    }

    private companion object {

        const val PAGE_SIZE = 20
    }
}
