package pl.hejtownik.core.repo

import io.ktor.http.HttpMethod
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.AuthMode
import pl.hejtownik.core.api.HejtoApi
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.model.UserQuest

interface QuestRepository : QuestReader {
    suspend fun start(): ApiResult<Unit>
}

interface QuestReader {
    suspend fun list(page: Int = 1, pageSize: Int = 20, refreshOn401: Boolean = true): ApiResult<Page<UserQuest>>
}

internal class HejtoQuestRepository(private val api: HejtoApi) : QuestRepository {

    override suspend fun list(page: Int, pageSize: Int, refreshOn401: Boolean): ApiResult<Page<UserQuest>> {
        val query = listOf(
            "page" to page.coerceAtLeast(1).toString(),
            "limit" to snapPageSize(pageSize).toString(),
            "orderBy" to "createdAt",
            "orderDir" to "desc",
        )
        return api.getPage(PATH, query, UserQuest.serializer(), AuthMode.Required, refreshOn401)
    }

    override suspend fun start(): ApiResult<Unit> = api.callNoContent(HttpMethod.Post, PATH, authMode = AuthMode.Required, explainRefusals = true)

    private companion object {
        const val PATH = "/account/quests"
    }
}
