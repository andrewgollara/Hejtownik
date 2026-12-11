package pl.hejtownik.android.detail

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.Embedded
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.model.Comment
import pl.hejtownik.core.model.Post
import pl.hejtownik.core.model.UploadedImage
import pl.hejtownik.core.repo.CommentOrder
import pl.hejtownik.core.repo.FeedQuery
import pl.hejtownik.core.repo.NewPost
import pl.hejtownik.core.repo.PostRepository
import pl.hejtownik.core.repo.ProfileOrder
import pl.hejtownik.core.repo.PostSearchQuery
import pl.hejtownik.core.repo.UploadTarget

data class CommentsCall(val slug: String, val page: Int, val order: CommentOrder, val pageSize: Int)

class FakeDetailRepository : PostRepository {

    var post: ApiResult<Post> = ApiResult.Err(ApiError.NotFound)
    var postGate: CompletableDeferred<Unit>? = null
    val postCalls = mutableListOf<String>()

    val commentPages = mutableMapOf<Pair<CommentOrder, Int>, List<Comment>>()
    var commentsFailure: ApiError? = null

    var totalPages: Int? = null
    var commentsGate: CompletableDeferred<Unit>? = null

    var totalRows: Int? = null
    var pageFor: ((order: CommentOrder, limit: Int) -> List<Comment>)? = null
    val commentCalls = mutableListOf<CommentsCall>()

    var ignoreCancellation: Boolean = false

    val writeCalls = mutableListOf<String>()
    var writeResult: ApiResult<Unit> = ApiResult.Ok(Unit)
    var writeGate: CompletableDeferred<Unit>? = null

    fun serve(order: CommentOrder, page: Int, vararg items: Comment) {
        commentPages[order to page] = items.toList()
    }

    var similarResult: ApiResult<List<Post>> = ApiResult.Ok(emptyList())
    val similarCalls = mutableListOf<List<Any?>>()

    override suspend fun similar(slug: String, showNsfw: Boolean?, showControversial: Boolean?, showWarContent: Boolean?): ApiResult<List<Post>> {
        similarCalls += listOf(slug, showNsfw, showControversial, showWarContent)
        return similarResult
    }

    override suspend fun post(slug: String): ApiResult<Post> {
        postCalls += slug
        val answer = post
        awaitGate(postGate)
        return answer
    }

    override suspend fun comments(slug: String, page: Int, order: CommentOrder, pageSize: Int): ApiResult<Page<Comment>> {
        commentCalls += CommentsCall(slug, page, order, pageSize)
        val failure = commentsFailure
        val rows = totalRows
        val items = if (rows != null && page == 1) pageFor?.invoke(order, pageSize).orEmpty() else commentPages[order to page] ?: emptyList()
        val pages = if (rows != null) (rows + pageSize - 1) / pageSize else totalPages ?: page
        val total = rows ?: pages
        awaitGate(commentsGate)
        failure?.let { return ApiResult.Err(it) }
        return ApiResult.Ok(Page(page = page, limit = pageSize, pages = pages, total = total, embedded = Embedded(items)))
    }

    override suspend fun userComments(username: String, page: Int, order: ProfileOrder, pageSize: Int): ApiResult<Page<Comment>> =
        ApiResult.Err(ApiError.NotFound)

    override suspend fun like(slug: String) = write("like:$slug")
    override suspend fun unlike(slug: String) = write("unlike:$slug")
    override suspend fun likeComment(slug: String, commentUuid: String) = write("likeComment:$slug:$commentUuid")
    override suspend fun unlikeComment(slug: String, commentUuid: String) = write("unlikeComment:$slug:$commentUuid")

    private suspend fun write(call: String): ApiResult<Unit> {
        writeCalls += call
        writeGate?.await()
        return writeResult
    }

    private suspend fun awaitGate(gate: CompletableDeferred<Unit>?) {
        if (gate == null) return
        if (ignoreCancellation) withContext(NonCancellable) { gate.await() } else gate.await()
    }

    override suspend fun feed(query: FeedQuery): ApiResult<Page<Post>> = unused()
    override suspend fun searchPosts(query: PostSearchQuery): ApiResult<Page<Post>> = unused()
    override suspend fun favorite(slug: String) = write("favorite:$slug")
    override suspend fun unfavorite(slug: String) = write("unfavorite:$slug")
    override suspend fun follow(slug: String) = write("follow:$slug")
    override suspend fun unfollow(slug: String) = write("unfollow:$slug")
    override suspend fun createComment(slug: String, content: String, parent: String?, imageUuids: List<String>): ApiResult<Unit> = unused()
    override suspend fun createPost(post: NewPost): ApiResult<Unit> = unused()
    override suspend fun votePoll(pollUuid: String, option: Int): ApiResult<Unit> = write("votePoll:$pollUuid:$option")
    override suspend fun editPost(slug: String, post: NewPost): ApiResult<Unit> = unused()
    override suspend fun editComment(slug: String, commentUuid: String, content: String, parent: String?, imageUuids: List<String>, replaceImages: Boolean): ApiResult<Unit> = unused()
    override suspend fun deletePost(slug: String): ApiResult<Unit> = unused()
    override suspend fun deleteComment(slug: String, commentUuid: String): ApiResult<Unit> = unused()
    override suspend fun uploadImage(bytes: ByteArray, filename: String, mime: String, target: UploadTarget): ApiResult<UploadedImage> = unused()

    private fun unused(): Nothing = error("not used by the post screen")
}
