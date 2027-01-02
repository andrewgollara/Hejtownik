package pl.hejtownik.core.livewatch.source

import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.livewatch.TestEpoch
import pl.hejtownik.core.model.Comment
import pl.hejtownik.core.model.Post
import pl.hejtownik.core.model.Report
import pl.hejtownik.core.model.ReportStatus
import pl.hejtownik.core.model.UserSummary
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant


internal fun at(n: Int): Instant = TestEpoch + n.seconds

internal fun post(n: Int, createdAt: Instant = at(n), title: String = "Tytul $n", body: String = "Tresc $n"): Post =
    Post(slug = "post-$n", uuid = "p$n", title = title, contentPlain = body, excerpt = "Wstep $n", author = UserSummary("autor$n"), createdAt = createdAt)

internal fun comment(n: Int, createdAt: Instant = at(n), body: String = "Komentarz $n"): Comment =
    Comment(uuid = "c$n", contentPlain = body, author = UserSummary("autor$n"), createdAt = createdAt, postSlug = "post-$n")

internal fun report(n: Int, status: String = "pending", createdAt: Instant? = at(n), decidedAt: Instant? = null, source: String = "user"): Report =
    Report(uuid = "r$n", reason = "spam-flood", type = "post", identifier = "post-$n", status = status, source = source, createdAt = createdAt, decidedAt = decidedAt)

@Suppress("UNUSED_PARAMETER")
internal fun <T> ok(items: List<T>, total: Int = items.size, limit: Int = 10, page: Int = 1, skipped: Int = 0): ApiResult<ReadPage<T>> =
    ApiResult.Ok(ReadPage(items, total, limit, skipped))

internal fun err(error: ApiError): ApiResult.Err = ApiResult.Err(error)

internal class ScriptedReads(override var permitted: Boolean = true) : LiveReads {
    class Call(val name: String, val page: Int, val limit: Int)

    val calls = mutableListOf<Call>()
    val posts = ArrayDeque<ApiResult<ReadPage<Post>>>()
    val comments = ArrayDeque<ApiResult<ReadPage<Comment>>>()
    val pending = ArrayDeque<ApiResult<ReadPage<Report>>>()
    val resolved = ArrayDeque<ApiResult<ReadPage<Report>>>()
    val rejected = ArrayDeque<ApiResult<ReadPage<Report>>>()
    val totals = ArrayDeque<ApiResult<Int>>()
    var onCall: (String) -> Unit = {}

    val names: List<String> get() = calls.map { it.name }

    private fun <T> take(name: String, queue: ArrayDeque<T>, page: Int = 1, limit: Int = 0): T {
        calls += Call(name, page, limit)
        onCall(name)
        return queue.removeFirstOrNull() ?: error("nothing queued for $name")
    }

    override suspend fun newestPosts(page: Int, limit: Int) = take("posts", posts, page, limit)
    override suspend fun newestComments(page: Int, limit: Int) = take("comments", comments, page, limit)
    override suspend fun pendingReports(limit: Int) = take("pending", pending, 1, limit)
    override suspend fun botPendingTotal() = take("bot", totals)
    override suspend fun decided(status: ReportStatus, limit: Int) =
        if (status == ReportStatus.Rejected) take("rejected", rejected, 1, limit) else take("resolved", resolved, 1, limit)
    override suspend fun posts24hTotal() = take("posts24h", totals)
    override suspend fun usersTotal() = take("users", totals)
}
