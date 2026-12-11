package pl.hejtownik.android.feed

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.Embedded
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.model.Comment
import pl.hejtownik.core.model.Post
import pl.hejtownik.core.model.Tag
import pl.hejtownik.core.model.UploadedImage
import pl.hejtownik.core.repo.CommentOrder
import pl.hejtownik.core.repo.FeedQuery
import pl.hejtownik.core.repo.NewPost
import pl.hejtownik.core.repo.PostRepository
import pl.hejtownik.core.repo.ProfileOrder
import pl.hejtownik.core.repo.PostSearchQuery
import pl.hejtownik.core.repo.TagRepository
import pl.hejtownik.core.repo.UploadTarget

class FakePostRepository : PostRepository {
    val feedPages = mutableMapOf<Int, List<Post>>()
    val feedQueries = mutableListOf<FeedQuery>()

    var lastPage: Int? = null
    var feedFailure: ApiError? = null
    var gate: CompletableDeferred<Unit>? = null

    var ignoreCancellation: Boolean = false

    val likeCalls = mutableListOf<String>()
    var likeResult: ApiResult<Unit> = ApiResult.Ok(Unit)
    var likeGate: CompletableDeferred<Unit>? = null

    override suspend fun feed(query: FeedQuery): ApiResult<Page<Post>> {
        feedQueries += query

        val failure = feedFailure
        val items = feedPages[query.page] ?: emptyList()
        val pages = lastPage ?: 1000
        val waiting = gate
        if (waiting != null) {
            if (ignoreCancellation) withContext(NonCancellable) { waiting.await() } else waiting.await()
        }
        failure?.let { return ApiResult.Err(it) }
        return ApiResult.Ok(Page(page = query.page, limit = query.pageSize, pages = pages, total = pages * query.pageSize, embedded = Embedded(items)))
    }

    val searchPages = mutableMapOf<Int, List<Post>>()
    val searchQueries = mutableListOf<PostSearchQuery>()

    override suspend fun searchPosts(query: PostSearchQuery): ApiResult<Page<Post>> {
        searchQueries += query
        val failure = feedFailure
        val items = searchPages[query.page] ?: emptyList()
        val pages = lastPage ?: 1000
        val waiting = gate
        if (waiting != null) {
            if (ignoreCancellation) withContext(NonCancellable) { waiting.await() } else waiting.await()
        }
        failure?.let { return ApiResult.Err(it) }
        return ApiResult.Ok(Page(page = query.page, limit = 10, pages = pages, total = pages * 10, embedded = Embedded(items)))
    }

    override suspend fun like(slug: String): ApiResult<Unit> {
        likeCalls += "like:$slug"
        likeGate?.await()
        return likeResult
    }

    override suspend fun unlike(slug: String): ApiResult<Unit> {
        likeCalls += "unlike:$slug"
        likeGate?.await()
        return likeResult
    }

    var similarResult: ApiResult<List<Post>> = ApiResult.Ok(emptyList())
    val similarCalls = mutableListOf<List<Any?>>()

    override suspend fun similar(slug: String, showNsfw: Boolean?, showControversial: Boolean?, showWarContent: Boolean?): ApiResult<List<Post>> {
        similarCalls += listOf(slug, showNsfw, showControversial, showWarContent)
        return similarResult
    }

    override suspend fun post(slug: String): ApiResult<Post> = unused()
    override suspend fun comments(slug: String, page: Int, order: CommentOrder, pageSize: Int): ApiResult<Page<Comment>> = unused()

    val userCommentPages = mutableMapOf<Int, List<Comment>>()
    val userCommentCalls = mutableListOf<String>()
    var userCommentsFailure: ApiError? = null
    var userCommentsGate: CompletableDeferred<Unit>? = null

    var lastCommentPage: Int? = null

    override suspend fun userComments(username: String, page: Int, order: ProfileOrder, pageSize: Int): ApiResult<Page<Comment>> {
        userCommentCalls += "$username:$page:$order"
        val failure = userCommentsFailure
        val items = userCommentPages[page] ?: emptyList()
        val pages = lastCommentPage ?: 1
        userCommentsGate?.await()
        failure?.let { return ApiResult.Err(it) }
        return ApiResult.Ok(Page(page = page, limit = pageSize, pages = pages, total = pages * pageSize, embedded = Embedded(items)))
    }
    override suspend fun favorite(slug: String) = writeCall("favorite:$slug")
    override suspend fun unfavorite(slug: String) = writeCall("unfavorite:$slug")
    override suspend fun follow(slug: String) = writeCall("follow:$slug")
    override suspend fun unfollow(slug: String) = writeCall("unfollow:$slug")

    private suspend fun writeCall(call: String): ApiResult<Unit> {
        likeCalls += call
        likeGate?.await()
        return likeResult
    }

    override suspend fun likeComment(slug: String, commentUuid: String): ApiResult<Unit> = writeCall("likeComment:$slug:$commentUuid")
    override suspend fun unlikeComment(slug: String, commentUuid: String): ApiResult<Unit> = writeCall("unlikeComment:$slug:$commentUuid")
    override suspend fun createComment(slug: String, content: String, parent: String?, imageUuids: List<String>): ApiResult<Unit> = unused()
    override suspend fun createPost(post: NewPost): ApiResult<Unit> = unused()
    override suspend fun votePoll(pollUuid: String, option: Int): ApiResult<Unit> = unused()
    override suspend fun editPost(slug: String, post: NewPost): ApiResult<Unit> = unused()
    override suspend fun editComment(slug: String, commentUuid: String, content: String, parent: String?, imageUuids: List<String>, replaceImages: Boolean): ApiResult<Unit> = unused()
    override suspend fun deletePost(slug: String): ApiResult<Unit> = unused()
    override suspend fun deleteComment(slug: String, commentUuid: String): ApiResult<Unit> = unused()
    override suspend fun uploadImage(bytes: ByteArray, filename: String, mime: String, target: UploadTarget): ApiResult<UploadedImage> = unused()

    private fun unused(): Nothing = error("not used by the feed")
}

class FakeTagRepository : TagRepository {

    val calls = mutableListOf<Pair<String?, Int>>()
    val answers = mutableMapOf<Pair<String?, Int>, List<Tag>>()
    var failure: ApiError? = null
    var gate: CompletableDeferred<Unit>? = null

    var ignoreCancellation: Boolean = false

    var suggestions: List<String> = emptyList()
    val suggestionCalls = mutableListOf<Triple<String?, String?, Int>>()
    var suggestionFailure: ApiError? = null
    var suggestionGate: CompletableDeferred<Unit>? = null

    override suspend fun tagSuggestions(title: String?, content: String?, limit: Int): ApiResult<List<String>> {
        suggestionCalls += Triple(title, content, limit)
        val failed = suggestionFailure
        val answer = suggestions
        suggestionGate?.await()
        failed?.let { return ApiResult.Err(it) }
        return ApiResult.Ok(answer)
    }

    override suspend fun tags(query: String?, page: Int, pageSize: Int): ApiResult<Page<Tag>> {
        calls += query to page
        val failed = failure
        val items = answers[query to page] ?: emptyList()
        val waiting = gate
        if (waiting != null) {
            if (ignoreCancellation) withContext(NonCancellable) { waiting.await() } else waiting.await()
        }
        failed?.let { return ApiResult.Err(it) }
        return ApiResult.Ok(Page(page = page, limit = pageSize, pages = 1000, total = 1000 * pageSize, embedded = Embedded(items)))
    }

    val details = mutableMapOf<String, ApiResult<Tag>>()
    var detailGate: CompletableDeferred<Unit>? = null

    val detailCalls = mutableListOf<String>()
    var writeResult: ApiResult<Unit> = ApiResult.Ok(Unit)

    override suspend fun tag(name: String): ApiResult<Tag> {
        detailCalls += "tag:$name"
        val answer = details[name] ?: ApiResult.Err(ApiError.NotFound)
        detailGate?.await()
        return answer
    }

    val followedPages = mutableMapOf<Int, ApiResult<Page<Tag>>>()
    val blockedPages = mutableMapOf<Int, ApiResult<Page<Tag>>>()

    fun tagPage(vararg names: String, number: Int = 1, hasNext: Boolean = false): ApiResult<Page<Tag>> =
        ApiResult.Ok(Page(page = number, limit = 50, pages = if (hasNext) number + 1 else number, total = 100, embedded = Embedded(names.map { Tag(name = it) })))

    override suspend fun followedTags(page: Int, pageSize: Int): ApiResult<Page<Tag>> {
        detailCalls += "followed:$page"
        return followedPages[page] ?: tagPage(number = page)
    }

    override suspend fun blockedTags(page: Int, pageSize: Int): ApiResult<Page<Tag>> {
        detailCalls += "blocked:$page"
        return blockedPages[page] ?: tagPage(number = page)
    }

    override suspend fun follow(name: String): ApiResult<Unit> = write("follow:$name")
    override suspend fun unfollow(name: String): ApiResult<Unit> = write("unfollow:$name")
    override suspend fun block(name: String): ApiResult<Unit> = write("block:$name")
    override suspend fun unblock(name: String): ApiResult<Unit> = write("unblock:$name")

    private fun write(call: String): ApiResult<Unit> {
        detailCalls += call
        return writeResult
    }
}
