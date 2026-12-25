package pl.hejtownik.android.notifications

import kotlinx.coroutines.CompletableDeferred
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import pl.hejtownik.android.feed.RelativeTimeStrings
import pl.hejtownik.android.feed.TestRelativeTimeStrings
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.Embedded
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.model.Notification
import pl.hejtownik.core.model.PostNotification
import pl.hejtownik.core.model.UserSummary
import pl.hejtownik.core.repo.NotificationRepository
import pl.hejtownik.core.repo.NotificationScope
import kotlin.time.Instant

internal object TestNotificationStrings : NotificationStrings, RelativeTimeStrings by TestRelativeTimeStrings {
    override fun title(kind: NotificationKind, sender: String?): String = "$kind:${sender.orEmpty()}"
}

internal val NotificationNow: Instant = Instant.parse("2026-10-04T12:00:00+02:00")

internal fun testNotification(
    uuid: String = "n-1",
    type: String = "post_comment",
    createdAt: Instant = Instant.parse("2026-10-04T11:00:00+02:00"),
    excerpt: String? = "Fajny wpis",
    content: String? = null,
    status: String? = null,
    sender: String? = "kasia",
    readAt: Instant? = null,
    groupType: String? = null,
    resourceName: String? = null,
    resourceAction: String? = null,
    unreadCount: Int? = null,
    senderAvatar: pl.hejtownik.core.model.ImageRef? = null,
    raw: JsonObject? = buildJsonObject {},
): Notification = Notification(
    uuid = uuid,
    type = type,
    createdAt = createdAt,
    groupType = groupType,
    excerpt = excerpt,
    status = status,
    sender = sender?.let { UserSummary(username = it, avatar = senderAvatar) },
    resourceName = resourceName,
    resourceAction = resourceAction,
    content = content,
    readAt = readAt,
    unreadCount = unreadCount,
    raw = raw,
)

internal class FakeNotificationRepository : NotificationRepository {
    val pages = mutableMapOf<Pair<NotificationScope, Int>, List<Notification>>()
    var failure: ApiError? = null
    var gate: CompletableDeferred<Unit>? = null

    var duringList: (() -> Unit)? = null

    val listCalls = mutableListOf<Pair<NotificationScope, Int>>()

    val listRefreshFlags = mutableListOf<Boolean>()
    var markAllReadCalls = 0
    var markAllReadResult: ApiResult<Unit> = ApiResult.Ok(Unit)
    var markAllReadGate: CompletableDeferred<Unit>? = null

    override suspend fun list(page: Int, scope: NotificationScope, pageSize: Int, refreshOn401: Boolean): ApiResult<Page<Notification>> {
        listCalls += scope to page
        listRefreshFlags += refreshOn401
        duringList?.invoke()
        val items = pages[scope to page] ?: emptyList()
        val failed = failure
        gate?.await()
        failed?.let { return ApiResult.Err(it) }
        return ApiResult.Ok(Page(page = page, limit = pageSize, pages = 1000, total = 1000 * pageSize, embedded = Embedded(items)))
    }

    var forPostCommentUuids: List<String?> = emptyList()
    var forPostFailure: ApiError? = null
    var forPostGate: CompletableDeferred<Unit>? = null

    var forPostReadCommentUuids: List<String?> = emptyList()
    var forPostReadFailure: ApiError? = null

    val forPostCalls = mutableListOf<String>()
    val forPostStatuses = mutableListOf<String>()

    override suspend fun forPost(slug: String, status: String, page: Int, pageSize: Int): ApiResult<Page<PostNotification>> {
        forPostCalls += slug
        forPostStatuses += status
        forPostGate?.await()
        val read = status == "read"
        (if (read) forPostReadFailure else forPostFailure)?.let { return ApiResult.Err(it) }
        val items = (if (read) forPostReadCommentUuids else forPostCommentUuids).mapIndexed { index, comment ->
            PostNotification(uuid = "pn-$index", type = "post_comment", createdAt = Instant.parse("2026-10-04T11:00:00+02:00"), commentUuid = comment)
        }
        return ApiResult.Ok(Page(page = page, limit = pageSize, pages = 1, total = items.size, embedded = Embedded(items)))
    }

    override suspend fun markAllRead(): ApiResult<Unit> {
        markAllReadCalls++
        markAllReadGate?.await()
        return markAllReadResult
    }

    val markReadCalls = mutableListOf<List<String>>()
    var markReadResult: ApiResult<Int?> = ApiResult.Ok(1)
    var markReadGate: CompletableDeferred<Unit>? = null

    val markReadResults = ArrayDeque<ApiResult<Int?>>()

    override suspend fun markRead(uuids: List<String>): ApiResult<Int?> {
        markReadCalls += uuids
        markReadGate?.await()
        return markReadResults.removeFirstOrNull() ?: markReadResult
    }

    val markPostReadCalls = mutableListOf<Pair<String, Boolean>>()
    var markPostReadResult: ApiResult<Int?> = ApiResult.Ok(1)
    var markPostReadGate: CompletableDeferred<Unit>? = null

    override suspend fun markPostRead(slug: String, scopePostOnly: Boolean): ApiResult<Int?> {
        markPostReadCalls += slug to scopePostOnly
        markPostReadGate?.await()
        return markPostReadResult
    }
}
