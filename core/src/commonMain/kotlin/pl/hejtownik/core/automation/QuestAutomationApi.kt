package pl.hejtownik.core.automation

import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.map
import pl.hejtownik.core.model.Post
import pl.hejtownik.core.model.UserQuest
import pl.hejtownik.core.repo.FeedQuery
import pl.hejtownik.core.repo.FeedSort
import pl.hejtownik.core.repo.Period
import pl.hejtownik.core.repo.PostRepository
import pl.hejtownik.core.repo.QuestRepository

enum class AutomationFeed { Hot, New }

data class AutomationPost(
    val slug: String,
    val liked: Boolean,
    val commented: Boolean,
    val own: Boolean,
    val likesEnabled: Boolean = true,
    val commentsEnabled: Boolean = true,
    val sensitive: Boolean = false,
)

interface QuestAutomationApi {
    suspend fun quests(): ApiResult<List<UserQuest>>
    suspend fun posts(feed: AutomationFeed): ApiResult<List<AutomationPost>>
    suspend fun like(slug: String): ApiResult<Unit>
    suspend fun comment(slug: String, text: String): ApiResult<Unit>
    suspend fun startQuest(): ApiResult<Unit>
}

class HejtoQuestAutomationApi(
    private val posts: PostRepository,
    private val quests: QuestRepository,
    private val ownName: () -> String?,
) : QuestAutomationApi {

    override suspend fun quests(): ApiResult<List<UserQuest>> = quests.list(page = 1, pageSize = 20).map { it.items }

    override suspend fun posts(feed: AutomationFeed): ApiResult<List<AutomationPost>> {
        val query = when (feed) {
            AutomationFeed.Hot -> FeedQuery(sort = FeedSort.Hot, period = Period.Hours24, page = 1, pageSize = 20)
            AutomationFeed.New -> FeedQuery(sort = FeedSort.Newest, period = Period.All, page = 1, pageSize = 20)
        }
        val me = ownName()
        return posts.feed(query).map { page -> page.items.map { it.toAutomationPost(me) } }
    }

    override suspend fun like(slug: String): ApiResult<Unit> = posts.like(slug)

    override suspend fun comment(slug: String, text: String): ApiResult<Unit> = posts.createComment(slug, text)

    override suspend fun startQuest(): ApiResult<Unit> = quests.start()
}

internal fun Post.toAutomationPost(me: String?): AutomationPost = AutomationPost(
    slug = slug,
    liked = isLiked,
    commented = isCommented,

    own = me == null || author.username.equals(me, ignoreCase = true),
    likesEnabled = likesEnabled,
    commentsEnabled = commentsEnabled,
    sensitive = nsfw || controversial || warContent || masked || isDeleted || explicitLanguage,
)
