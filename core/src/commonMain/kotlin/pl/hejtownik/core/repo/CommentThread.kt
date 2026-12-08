package pl.hejtownik.core.repo

import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.model.Comment
import pl.hejtownik.core.model.threadSize

internal const val THREAD_PROBE_LIMIT = 100

const val MAX_COMMENTS_LIMIT = 2000

suspend fun PostRepository.commentThread(slug: String, order: CommentOrder = CommentOrder.Oldest): ApiResult<Page<Comment>> {
    val first = comments(slug, page = 1, order = order, pageSize = THREAD_PROBE_LIMIT)
    val page = (first as? ApiResult.Ok)?.value ?: return first

    if (page.limit >= page.total || page.items.sumOf { it.threadSize() } >= page.total) return first
    val second = comments(slug, page = 1, order = order, pageSize = page.total.coerceAtMost(MAX_COMMENTS_LIMIT))

    return if (second is ApiResult.Ok) second else first
}
