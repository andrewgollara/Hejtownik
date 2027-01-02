package pl.hejtownik.core.automation

import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.map
import pl.hejtownik.core.model.Comment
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
    val comments: List<AutomationComment> = emptyList(),
)

data class AutomationComment(
    val uuid: String,
    val postSlug: String,
    val author: String,
    val own: Boolean,
    val liked: Boolean,
    val likesEnabled: Boolean,
    val reported: Boolean,
    val explicit: Boolean,
    val deleted: Boolean,
    val blocked: Boolean,
    val snippet: String,
)

interface QuestAutomationApi {
    suspend fun quests(): ApiResult<List<UserQuest>>
    suspend fun posts(feed: AutomationFeed): ApiResult<List<AutomationPost>>
    suspend fun like(slug: String): ApiResult<Unit>
    suspend fun comment(slug: String, text: String): ApiResult<Unit>
    suspend fun likeComment(slug: String, uuid: String): ApiResult<Unit>

    fun blocksKnown(): Boolean

    fun isBlocked(author: String): Boolean
    suspend fun startQuest(): ApiResult<Unit>
}

class HejtoQuestAutomationApi(
    private val posts: PostRepository,
    private val quests: QuestRepository,
    private val ownName: () -> String?,
    private val blocked: (String) -> Boolean,
    private val blocksLoaded: () -> Boolean,
) : QuestAutomationApi {
    override fun blocksKnown(): Boolean = blocksLoaded()

    override fun isBlocked(author: String): Boolean = !blocksLoaded() || blocked(author)


    override suspend fun quests(): ApiResult<List<UserQuest>> = quests.list(page = 1, pageSize = 20).map { it.items }

    override suspend fun posts(feed: AutomationFeed): ApiResult<List<AutomationPost>> {
        val query = when (feed) {
            AutomationFeed.Hot -> FeedQuery(sort = FeedSort.Hot, period = Period.Hours24, page = 1, pageSize = 20)
            AutomationFeed.New -> FeedQuery(sort = FeedSort.Newest, period = Period.All, page = 1, pageSize = 20)
        }
        val me = ownName()
        return posts.feed(query).map { page -> page.items.map { it.toAutomationPost(me, ::isBlocked) } }
    }

    override suspend fun like(slug: String): ApiResult<Unit> = posts.like(slug)

    override suspend fun comment(slug: String, text: String): ApiResult<Unit> = posts.createComment(slug, text)

    override suspend fun likeComment(slug: String, uuid: String): ApiResult<Unit> = posts.likeComment(slug, uuid)

    override suspend fun startQuest(): ApiResult<Unit> = quests.start()
}

internal fun Post.toAutomationPost(me: String?, isBlocked: (String) -> Boolean = { false }): AutomationPost = AutomationPost(
    slug = slug,
    liked = isLiked,
    commented = isCommented,

    own = me == null || author.username.equals(me, ignoreCase = true),
    likesEnabled = likesEnabled,
    commentsEnabled = commentsEnabled,
    sensitive = nsfw || controversial || warContent || masked || isDeleted || explicitLanguage,
    comments = comments.flatMap { it.withReplies() }.map { it.toAutomationComment(slug, me, isBlocked) },
)

private const val SNIPPET_LENGTH = 60
private const val MAX_REPLY_DEPTH = 8

private fun Comment.withReplies(depth: Int = 0): List<Comment> =
    if (depth >= MAX_REPLY_DEPTH) listOf(this) else listOf(this) + replies.flatMap { it.withReplies(depth + 1) }

internal fun Comment.toAutomationComment(postSlug: String, me: String?, isBlocked: (String) -> Boolean): AutomationComment = AutomationComment(
    uuid = uuid,
    postSlug = this.postSlug ?: postSlug,
    author = author.username,
    own = me == null || author.username.equals(me, ignoreCase = true),
    liked = isLiked,
    likesEnabled = likesEnabled,
    reported = isReported || (numReports ?: 0) > 0,
    explicit = explicitLanguage,
    deleted = isDeleted,
    blocked = isBlocked(author.username),
    snippet = contentPlain.ifBlank { content }.split(Regex("""\s+""")).filter { it.isNotEmpty() }.joinToString(" ").take(SNIPPET_LENGTH),
)
