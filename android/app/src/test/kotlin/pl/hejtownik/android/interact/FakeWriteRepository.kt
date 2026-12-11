package pl.hejtownik.android.interact

import kotlinx.coroutines.CompletableDeferred
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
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

data class UploadCall(val size: Int, val filename: String, val mime: String, val target: UploadTarget)

class FakeWriteRepository : PostRepository {
    val calls = mutableListOf<String>()
    val results = mutableMapOf<String, ApiResult<Unit>>()
    var defaultResult: ApiResult<Unit> = ApiResult.Ok(Unit)
    val gates = mutableMapOf<String, CompletableDeferred<Unit>>()

    val commentCalls = mutableListOf<CommentCall>()

    val postCalls = mutableListOf<NewPost>()

    val uploadScript = ArrayDeque<ApiResult<UploadedImage>>()
    var defaultUpload: ApiResult<UploadedImage> = ApiResult.Ok(UploadedImage(uuid = "uploaded"))
    val uploadCalls = mutableListOf<UploadCall>()
    var uploadGate: CompletableDeferred<Unit>? = null

    data class CommentCall(val slug: String, val content: String, val parent: String?, val imageUuids: List<String>)

    private suspend fun write(verb: String, call: String): ApiResult<Unit> {
        calls += call
        gates[verb]?.await()
        return results[verb] ?: defaultResult
    }

    override suspend fun like(slug: String) = write("like", "like:$slug")
    override suspend fun unlike(slug: String) = write("unlike", "unlike:$slug")
    override suspend fun favorite(slug: String) = write("favorite", "favorite:$slug")
    override suspend fun unfavorite(slug: String) = write("unfavorite", "unfavorite:$slug")
    override suspend fun follow(slug: String) = write("follow", "follow:$slug")
    override suspend fun unfollow(slug: String) = write("unfollow", "unfollow:$slug")
    override suspend fun likeComment(slug: String, commentUuid: String) = write("likeComment", "likeComment:$slug:$commentUuid")
    override suspend fun unlikeComment(slug: String, commentUuid: String) = write("unlikeComment", "unlikeComment:$slug:$commentUuid")

    override suspend fun createComment(slug: String, content: String, parent: String?, imageUuids: List<String>): ApiResult<Unit> {
        commentCalls += CommentCall(slug, content, parent, imageUuids)
        return write("createComment", "createComment:$slug")
    }

    override suspend fun createPost(post: NewPost): ApiResult<Unit> {
        postCalls += post
        return write("createPost", "createPost")
    }

    data class EditCall(val slug: String, val commentUuid: String?, val content: String, val parent: String?, val imageUuids: List<String>, val replaceImages: Boolean = false)

    val editCalls = mutableListOf<EditCall>()
    val editedPosts = mutableListOf<Pair<String, NewPost>>()

    override suspend fun votePoll(pollUuid: String, option: Int) = write("votePoll", "votePoll:$pollUuid:$option")

    override suspend fun editPost(slug: String, post: NewPost): ApiResult<Unit> {
        editedPosts += slug to post
        return write("editPost", "editPost:$slug")
    }

    override suspend fun editComment(slug: String, commentUuid: String, content: String, parent: String?, imageUuids: List<String>, replaceImages: Boolean): ApiResult<Unit> {
        editCalls += EditCall(slug, commentUuid, content, parent, imageUuids, replaceImages)
        return write("editComment", "editComment:$slug:$commentUuid")
    }

    override suspend fun deletePost(slug: String) = write("deletePost", "deletePost:$slug")

    override suspend fun deleteComment(slug: String, commentUuid: String) = write("deleteComment", "deleteComment:$slug:$commentUuid")

    override suspend fun uploadImage(bytes: ByteArray, filename: String, mime: String, target: UploadTarget): ApiResult<UploadedImage> {
        uploadCalls += UploadCall(bytes.size, filename, mime, target)
        uploadGate?.await()
        return uploadScript.removeFirstOrNull() ?: defaultUpload
    }

    override suspend fun feed(query: FeedQuery): ApiResult<Page<Post>> = ApiResult.Err(ApiError.NotFound)
    override suspend fun searchPosts(query: PostSearchQuery): ApiResult<Page<Post>> = ApiResult.Err(ApiError.NotFound)
    override suspend fun similar(slug: String, showNsfw: Boolean?, showControversial: Boolean?, showWarContent: Boolean?): ApiResult<List<Post>> = ApiResult.Err(ApiError.NotFound)

    var postAnswer: ApiResult<Post> = ApiResult.Err(ApiError.NotFound)
    var postReads = 0

    override suspend fun post(slug: String): ApiResult<Post> {
        postReads++
        return postAnswer
    }
    override suspend fun comments(slug: String, page: Int, order: CommentOrder, pageSize: Int): ApiResult<Page<Comment>> =
        ApiResult.Err(ApiError.NotFound)
    override suspend fun userComments(username: String, page: Int, order: ProfileOrder, pageSize: Int): ApiResult<Page<Comment>> =
        ApiResult.Err(ApiError.NotFound)
}
