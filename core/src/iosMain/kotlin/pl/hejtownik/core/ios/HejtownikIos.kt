package pl.hejtownik.core.ios

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.koin.core.Koin
import org.koin.dsl.koinApplication
import pl.hejtownik.core.CoreLogger
import pl.hejtownik.core.auth.Credentials
import pl.hejtownik.core.auth.PlatformSecretStore
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.bridge.BridgeCommentsResult
import pl.hejtownik.core.bridge.BridgeCommunitiesResult
import pl.hejtownik.core.bridge.BridgeNotificationsResult
import pl.hejtownik.core.bridge.BridgeProfileResult
import pl.hejtownik.core.bridge.BridgeTagsResult
import pl.hejtownik.core.bridge.BridgeUsersResult
import pl.hejtownik.core.bridge.toNotificationsResult
import pl.hejtownik.core.bridge.toProfileResult
import pl.hejtownik.core.bridge.toTagsResult
import pl.hejtownik.core.bridge.toUsersResult
import pl.hejtownik.core.bridge.BridgeFeedResult
import pl.hejtownik.core.bridge.BridgeLoginResult
import pl.hejtownik.core.bridge.BridgePostResult
import pl.hejtownik.core.bridge.BridgeSession
import pl.hejtownik.core.bridge.BridgeWriteResult
import pl.hejtownik.core.bridge.toBridge
import pl.hejtownik.core.bridge.toCommentsResult
import pl.hejtownik.core.bridge.toCommunitiesResult
import pl.hejtownik.core.bridge.toFeedResult
import pl.hejtownik.core.bridge.toPostResult
import pl.hejtownik.core.bridge.toWriteResult
import pl.hejtownik.core.di.authModule
import pl.hejtownik.core.di.contentModule
import pl.hejtownik.core.di.coreModule
import pl.hejtownik.core.platform.defaultUserAgent
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.repo.CommentOrder
import pl.hejtownik.core.repo.CommunityRepository
import pl.hejtownik.core.repo.EditableText
import pl.hejtownik.core.repo.NewPost
import pl.hejtownik.core.repo.NotificationRepository
import pl.hejtownik.core.repo.PostSearchQuery
import pl.hejtownik.core.repo.TagRepository
import pl.hejtownik.core.repo.UserRepository
import pl.hejtownik.core.repo.asEditable
import pl.hejtownik.core.repo.FeedQuery
import pl.hejtownik.core.repo.FeedSort
import pl.hejtownik.core.repo.Period
import pl.hejtownik.core.repo.PostRepository

class BridgeSubscription internal constructor(private val job: Job) {
    fun cancel() {
        job.cancel()
    }
}

object HejtownikIos {
    private var koin: Koin? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    val isStarted: Boolean get() = koin != null

    fun start(logger: CoreLogger?) {
        if (koin != null) return
        val log = logger ?: CoreLogger.None
        val userAgent = defaultUserAgent()
        val application = koinApplication {
            modules(
                coreModule(userAgent, log),
                authModule(PlatformSecretStore(), userAgent, log),
                contentModule(),
            )
        }
        koin = application.koin
        val manager: SessionManager = application.koin.get()
        scope.launch { manager.restore() }
    }

    private fun requireKoin(): Koin = koin ?: error("HejtownikIos.start() must be called before anything else")

    private val sessions: SessionManager get() = requireKoin().get()

    private val posts: PostRepository get() = requireKoin().get()

    fun currentSession(): BridgeSession = sessions.state.value.toBridge()

    fun observeSession(onChange: (BridgeSession) -> Unit): BridgeSubscription {
        val manager = sessions
        val job = scope.launch {
            manager.state.collect { state -> onChange(state.toBridge()) }
        }
        return BridgeSubscription(job)
    }

    suspend fun login(username: String, password: String, rememberPassword: Boolean): BridgeLoginResult =
        sessions.login(Credentials(username, password), rememberPassword).toBridge()

    suspend fun logout() {
        sessions.logout()
    }

    suspend fun feed(sort: FeedSort, period: Period, tags: List<String>, page: Int, pageSize: Int): BridgeFeedResult =
        posts.feed(FeedQuery(sort = sort, period = period, tags = tags, page = page, pageSize = pageSize)).toFeedResult()

    suspend fun post(slug: String): BridgePostResult = posts.post(slug).toPostResult()

    suspend fun comments(slug: String, page: Int, order: CommentOrder, pageSize: Int): BridgeCommentsResult =
        posts.comments(slug, page, order, pageSize).toCommentsResult()

    suspend fun like(slug: String): BridgeWriteResult = posts.like(slug).toWriteResult()

    suspend fun unlike(slug: String): BridgeWriteResult = posts.unlike(slug).toWriteResult()

    suspend fun favorite(slug: String): BridgeWriteResult = posts.favorite(slug).toWriteResult()

    suspend fun unfavorite(slug: String): BridgeWriteResult = posts.unfavorite(slug).toWriteResult()

    suspend fun followPost(slug: String): BridgeWriteResult = posts.follow(slug).toWriteResult()

    suspend fun unfollowPost(slug: String): BridgeWriteResult = posts.unfollow(slug).toWriteResult()

    suspend fun likeComment(slug: String, commentUuid: String): BridgeWriteResult = posts.likeComment(slug, commentUuid).toWriteResult()

    suspend fun unlikeComment(slug: String, commentUuid: String): BridgeWriteResult = posts.unlikeComment(slug, commentUuid).toWriteResult()

    suspend fun createComment(slug: String, content: String, parentUuid: String?): BridgeWriteResult =
        posts.createComment(slug, content, parentUuid, emptyList()).toWriteResult()

    suspend fun editComment(slug: String, commentUuid: String, content: String, parentUuid: String?): BridgeWriteResult =
        posts.editComment(slug, commentUuid, content, parentUuid, emptyList()).toWriteResult()

    suspend fun deleteComment(slug: String, commentUuid: String): BridgeWriteResult = posts.deleteComment(slug, commentUuid).toWriteResult()

    suspend fun deletePost(slug: String): BridgeWriteResult = posts.deletePost(slug).toWriteResult()

    fun editableText(stored: String): String = EditableText.of(stored).text

    fun storedText(stored: String, edited: String): String = EditableText.of(stored).toStored(edited)

    suspend fun editPost(slug: String, content: String, title: String?): BridgeWriteResult {
        val current = when (val loaded = posts.post(slug)) {
            is ApiResult.Ok -> loaded.value
            is ApiResult.Err -> return BridgeWriteResult(loaded.error.toBridge())
        }
        val rewritten = current.asEditable(content, title)
            ?: return BridgeWriteResult(ApiError.Validation("this kind of post cannot be edited in the app").toBridge())
        return posts.editPost(slug, rewritten).toWriteResult()
    }

    suspend fun createPost(community: String, title: String?, link: String?, content: String, nsfw: Boolean): BridgeWriteResult {
        val post: NewPost = if (link != null) {
            NewPost.Link(community = community, title = title.orEmpty(), link = link, content = content, nsfw = nsfw)
        } else {
            NewPost.Discussion(community = community, content = content, nsfw = nsfw)
        }
        return posts.createPost(post).toWriteResult()
    }

    suspend fun communities(query: String?, page: Int, pageSize: Int): BridgeCommunitiesResult =
        requireKoin().get<CommunityRepository>().communities(query = query, page = page, pageSize = pageSize).toCommunitiesResult()

    suspend fun notifications(page: Int, pageSize: Int): BridgeNotificationsResult =
        requireKoin().get<NotificationRepository>().list(page = page, pageSize = pageSize).toNotificationsResult()

    suspend fun markAllNotificationsRead(): BridgeWriteResult =
        requireKoin().get<NotificationRepository>().markAllRead().toWriteResult()

    suspend fun profile(username: String): BridgeProfileResult = users.user(username).toProfileResult()

    suspend fun followUser(username: String): BridgeWriteResult = users.follow(username).toWriteResult()

    suspend fun unfollowUser(username: String): BridgeWriteResult = users.unfollow(username).toWriteResult()

    suspend fun blockUser(username: String): BridgeWriteResult = users.block(username).toWriteResult()

    suspend fun unblockUser(username: String): BridgeWriteResult = users.unblock(username).toWriteResult()

    suspend fun searchUsers(query: String, page: Int, pageSize: Int): BridgeUsersResult =
        users.search(query, page, pageSize).toUsersResult()

    suspend fun searchPosts(query: String, page: Int): BridgeFeedResult =
        posts.searchPosts(PostSearchQuery(text = query, page = page)).toFeedResult()

    suspend fun tags(query: String?, page: Int, pageSize: Int): BridgeTagsResult =
        requireKoin().get<TagRepository>().tags(query = query, page = page, pageSize = pageSize).toTagsResult()

    suspend fun followTag(name: String): BridgeWriteResult = requireKoin().get<TagRepository>().follow(name).toWriteResult()

    suspend fun unfollowTag(name: String): BridgeWriteResult = requireKoin().get<TagRepository>().unfollow(name).toWriteResult()

    private val users: UserRepository get() = requireKoin().get()
}
