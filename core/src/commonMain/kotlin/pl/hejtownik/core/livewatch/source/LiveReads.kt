package pl.hejtownik.core.livewatch.source

import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.AuthMode
import pl.hejtownik.core.api.HejtoApi
import pl.hejtownik.core.model.Comment
import pl.hejtownik.core.model.ModeratorLevel
import pl.hejtownik.core.model.Post
import pl.hejtownik.core.model.Report
import pl.hejtownik.core.model.ReportStatus
import kotlin.time.Clock

interface LiveReads {
    val permitted: Boolean

    suspend fun newestPosts(page: Int, limit: Int): ApiResult<ReadPage<Post>>

    suspend fun newestComments(page: Int, limit: Int): ApiResult<ReadPage<Comment>>

    suspend fun pendingReports(limit: Int): ApiResult<ReadPage<Report>>

    suspend fun botPendingTotal(): ApiResult<Int>

    suspend fun decided(status: ReportStatus, limit: Int): ApiResult<ReadPage<Report>>

    suspend fun posts24hTotal(): ApiResult<Int>

    suspend fun usersTotal(): ApiResult<Int>
}

fun liveReads(api: HejtoApi, clock: Clock = Clock.System, level: () -> ModeratorLevel): LiveReads = HejtoLiveReads(api, level, clock)

internal class HejtoLiveReads(
    private val api: HejtoApi,
    private val level: () -> ModeratorLevel,
    private val clock: Clock = Clock.System,
) : LiveReads {

    override val permitted: Boolean get() = level().isModerator

    override suspend fun newestPosts(page: Int, limit: Int): ApiResult<ReadPage<Post>> = pageOf(
        "/posts",
        listOf(
            "orderBy" to "p.createdAt",
            "orderDir" to "desc",
            "period" to "3h",
            "showNsfw" to "1",
            "showControversial" to "1",
            "showWarContent" to "1",
            "excludeBlockedUsers" to "0",
            "excludeBlockedTags" to "0",
            "excludeBlockedCommunities" to "0",
            "page" to page.coerceAtLeast(1).toString(),
            "limit" to limit.coerceIn(1, MAX_LIMIT).toString(),
        ),
        ReadPageSerializer(Post.serializer(), repair = repairingCreatedAt(clock::now)),
    )

    override suspend fun newestComments(page: Int, limit: Int): ApiResult<ReadPage<Comment>> = pageOf(
        "/post-comments",
        listOf(
            "orderBy" to "c.createdAt",
            "orderDir" to "desc",
            "page" to page.coerceAtLeast(1).toString(),
            "limit" to limit.coerceIn(1, MAX_LIMIT).toString(),
        ),
        ReadPageSerializer(Comment.serializer(), repair = repairingCreatedAt(clock::now)),
    )

    override suspend fun pendingReports(limit: Int): ApiResult<ReadPage<Report>> = pageOf(
        "/reports",
        listOf("status" to "pending", "orderBy" to "r.createdAt", "orderDir" to "desc", "limit" to reportLimit(limit)),
        ReadPageSerializer(Report.serializer()),
    )

    override suspend fun botPendingTotal(): ApiResult<Int> =
        totalOf("/reports", listOf("status" to "pending", "source" to "automoderator", "limit" to "5"))

    override suspend fun decided(status: ReportStatus, limit: Int): ApiResult<ReadPage<Report>> = pageOf(
        "/reports",
        listOf("status" to status.wire, "orderBy" to "r.decidedAt", "orderDir" to "desc", "limit" to reportLimit(limit)),
        ReadPageSerializer(Report.serializer()),
    )

    override suspend fun posts24hTotal(): ApiResult<Int> = totalOf("/posts", listOf("period" to "24h", "limit" to "5"))

    override suspend fun usersTotal(): ApiResult<Int> = totalOf("/users", listOf("limit" to "5"))

    private suspend fun <T> pageOf(
        path: String,
        query: List<Pair<String, String>>,
        serializer: KSerializer<ReadPage<T>>,
    ): ApiResult<ReadPage<T>> {
        if (!permitted) return DENIED
        return api.get(path, query, serializer, AuthMode.Required, refreshOn401 = false, detectChallenge = true, rateLimitRetries = 0)
    }

    private suspend fun totalOf(path: String, query: List<Pair<String, String>>): ApiResult<Int> {
        if (!permitted) return DENIED
        val answer = api.get(path, query, JsonElement.serializer(), AuthMode.Required, refreshOn401 = false, detectChallenge = true, rateLimitRetries = 0)
        return when (answer) {
            is ApiResult.Err -> answer
            is ApiResult.Ok -> {
                val total = ((answer.value as? JsonObject)?.get("total") as? JsonPrimitive)?.content?.trim()?.toIntOrNull()
                if (total != null && total >= 0) ApiResult.Ok(total) else ApiResult.Err(ApiError.Decoding(path, "total missing or not a count"))
            }
        }
    }

    private fun reportLimit(requested: Int): String = REPORT_PAGE_SIZES.firstOrNull { it >= requested }?.toString() ?: REPORT_PAGE_SIZES.last().toString()

    private companion object {
        val DENIED: ApiResult.Err = ApiResult.Err(ApiError.Forbidden)
        val REPORT_PAGE_SIZES = listOf(5, 10, 20, 50)
        const val MAX_LIMIT = 50
    }
}
