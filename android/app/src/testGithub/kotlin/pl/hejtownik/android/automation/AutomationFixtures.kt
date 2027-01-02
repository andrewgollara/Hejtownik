package pl.hejtownik.android.automation

import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.automation.AutomationFeed
import pl.hejtownik.core.automation.AutomationPost
import pl.hejtownik.core.automation.AutomationState
import pl.hejtownik.core.automation.QuestAutomationApi
import pl.hejtownik.core.automation.QuestAutomationStore
import pl.hejtownik.core.model.Quest
import pl.hejtownik.core.model.QuestStatus
import pl.hejtownik.core.model.UserQuest
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

internal class MovingClock(var current: Instant = Instant.fromEpochMilliseconds(1_790_751_775_000L)) : Clock {
    override fun now(): Instant = current
}

internal class MemoryAutomationStore(var state: AutomationState = AutomationState()) : QuestAutomationStore {
    override suspend fun load(): AutomationState = state
    var failSaves = false

    override suspend fun save(state: AutomationState) {
        if (failSaves) throw java.io.IOException("disk full")
        this.state = state
    }
}

internal class ScriptedApi(private val clock: MovingClock, threshold: Int = 3) : QuestAutomationApi {
    val calls = mutableListOf<String>()
    var failure: ApiResult.Err? = null
    private var progress = 0
    private val limit = threshold

    private fun quest() = UserQuest(
        uuid = "q1",
        status = if (progress >= limit) QuestStatus.Completed else QuestStatus.Active,
        progress = progress,
        createdAt = clock.current - 1.hours,
        expiredAt = clock.current + 20.hours,
        quest = Quest(name = "Rozdaj $limit piorunów", threshold = limit, scores = limit),
    )

    override suspend fun quests(): ApiResult<List<UserQuest>> {
        calls += "quests"
        failure?.let { return it }
        return ApiResult.Ok(listOf(quest()))
    }

    override suspend fun posts(feed: AutomationFeed): ApiResult<List<AutomationPost>> {
        calls += "posts"
        failure?.let { return it }
        return ApiResult.Ok((1..50).map { AutomationPost("p$it", liked = false, commented = false, own = false) })
    }

    var likes = 0

    override suspend fun like(slug: String): ApiResult<Unit> {
        calls += "like:$slug"
        failure?.let { return it }
        likes++
        progress++
        return ApiResult.Ok(Unit)
    }

    override suspend fun comment(slug: String, text: String): ApiResult<Unit> = error("not used")

    override suspend fun likeComment(slug: String, uuid: String): ApiResult<Unit> = error("not used")

    override fun blocksKnown(): Boolean = true

    override fun isBlocked(author: String): Boolean = false

    override suspend fun startQuest(): ApiResult<Unit> = error("not used")
}
