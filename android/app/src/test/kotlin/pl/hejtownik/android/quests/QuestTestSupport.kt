package pl.hejtownik.android.quests

import kotlinx.coroutines.CompletableDeferred
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.Embedded
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.model.Quest
import pl.hejtownik.core.model.QuestStatus
import pl.hejtownik.core.model.UserQuest
import pl.hejtownik.core.repo.QuestRepository
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

internal class FakeQuestRepository(var items: List<UserQuest> = emptyList()) : QuestRepository {
    var listFailure: ApiError? = null

    var listFailureDetail: String? = null
    var startResult: ApiResult<Unit> = ApiResult.Ok(Unit)
    var startGate: CompletableDeferred<Unit>? = null
    var lists = 0
    var starts = 0

    override suspend fun list(page: Int, pageSize: Int, refreshOn401: Boolean): ApiResult<Page<UserQuest>> {
        lists++
        listFailure?.let { return ApiResult.Err(it, listFailureDetail) }
        return ApiResult.Ok(Page(page = page, limit = pageSize, pages = 1, total = items.size, embedded = Embedded(items)))
    }

    override suspend fun start(): ApiResult<Unit> {
        starts++
        startGate?.await()
        return startResult
    }
}

internal class TestClock(var current: Instant = QuestNow) : Clock {
    override fun now(): Instant = current
    fun advance(by: Duration) {
        current += by
    }
}

internal val QuestNow: Instant = Instant.parse("2026-12-21T12:00:00Z")

internal fun userQuest(
    uuid: String = "q1",
    status: QuestStatus = QuestStatus.Active,
    created: Instant? = QuestNow - 2.hours,
    expires: Instant? = created?.plus(24.hours),
    progress: Int = 5,
    threshold: Int = 30,
    name: String = "Rozdaj 30 piorunów",
    description: String = "Rozdaj 30 piorunów postom.",
    points: Int = 30,
) = UserQuest(
    uuid = uuid,
    status = status,
    progress = progress,
    createdAt = created,
    expiredAt = expires,
    quest = Quest(name = name, description = description, threshold = threshold, scores = points),
)
