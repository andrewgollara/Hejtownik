package pl.hejtownik.core.repo

import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.AuthMode
import pl.hejtownik.core.api.HejtoApi
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.model.ModeratorLevel
import pl.hejtownik.core.model.Report
import pl.hejtownik.core.model.ReportSource
import pl.hejtownik.core.model.ReportStatus
import pl.hejtownik.core.model.ReportedType

enum class ReportOrder(val wire: String) {
    CreatedAt("r.createdAt"),
    DecidedAt("r.decidedAt"),
}

data class ReportFilter(
    val type: ReportedType? = null,
    val reason: String? = null,
    val status: ReportStatus? = null,
    val source: ReportSource? = null,
    val suggestionAgreed: Boolean? = null,
    val post: String? = null,
    val postComment: String? = null,
    val author: String? = null,
    val identifier: String? = null,
    val orderBy: ReportOrder? = null,
    val descending: Boolean = true,
    val limit: Int = 20,
)

interface ModerationRepository {

    suspend fun reports(filter: ReportFilter, page: Int = 1): ApiResult<Page<Report>>

    suspend fun report(uuid: String): ApiResult<Report>
}

fun moderationRepository(api: HejtoApi, level: () -> ModeratorLevel): ModerationRepository = HejtoModerationRepository(api, level)

internal class HejtoModerationRepository(
    private val api: HejtoApi,
    private val level: () -> ModeratorLevel,
) : ModerationRepository {

    override suspend fun reports(filter: ReportFilter, page: Int): ApiResult<Page<Report>> {
        if (!level().isModerator) return DENIED
        val query = buildList {
            filter.type?.let { add("type" to it.wire) }
            filter.reason?.trim()?.takeIf { it.isNotEmpty() }?.let { add("reason" to it) }
            filter.status?.let { add("status" to it.wire) }
            filter.source?.let { add("source" to it.wire) }
            filter.suggestionAgreed?.let { add("suggestionAgreed" to if (it) "1" else "0") }
            filter.post?.trim()?.takeIf { it.isNotEmpty() }?.let { add("post" to it) }
            filter.postComment?.trim()?.takeIf { it.isNotEmpty() }?.let { add("postComment" to it) }
            filter.author?.trim()?.takeIf { it.isNotEmpty() }?.let { add("author" to it) }
            filter.identifier?.trim()?.takeIf { it.isNotEmpty() }?.let { add("identifier" to it) }
            filter.orderBy?.let {
                add("orderBy" to it.wire)
                add("orderDir" to if (filter.descending) "desc" else "asc")
            }
            add("page" to page.coerceAtLeast(1).toString())
            add("limit" to snapPageSize(filter.limit).toString())
        }
        return api.getPage("/reports", query, Report.serializer(), AuthMode.Required, refreshOn401 = false)
    }

    override suspend fun report(uuid: String): ApiResult<Report> {
        if (!level().isModerator) return DENIED
        val path = apiPath("reports", uuid.trim()) ?: return PATH_REJECTED
        return api.get(path, deserializer = Report.serializer(), authMode = AuthMode.Required, refreshOn401 = false)
    }

    private companion object {
        val DENIED: ApiResult.Err = ApiResult.Err(ApiError.Forbidden)
    }
}
