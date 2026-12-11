package pl.hejtownik.core.repo

import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.AuthMode
import pl.hejtownik.core.api.HejtoApi
import pl.hejtownik.core.api.HejtoJson
import pl.hejtownik.core.api.Embedded
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.api.UploadPart
import pl.hejtownik.core.api.map
import pl.hejtownik.core.model.Comment
import pl.hejtownik.core.model.LenientListSerializer
import pl.hejtownik.core.model.Post
import pl.hejtownik.core.model.UploadedImage

interface PostRepository {

    suspend fun feed(query: FeedQuery): ApiResult<Page<Post>>

    suspend fun searchPosts(query: PostSearchQuery): ApiResult<Page<Post>>

    suspend fun similar(
        slug: String,
        showNsfw: Boolean? = null,
        showControversial: Boolean? = null,
        showWarContent: Boolean? = null,
    ): ApiResult<List<Post>>

    suspend fun post(slug: String): ApiResult<Post>

    suspend fun comments(
        slug: String,
        page: Int = 1,
        order: CommentOrder = CommentOrder.Oldest,
        pageSize: Int = 20,
    ): ApiResult<Page<Comment>>

    suspend fun userComments(
        username: String,
        page: Int = 1,
        order: ProfileOrder = ProfileOrder.Newest,
        pageSize: Int = 20,
    ): ApiResult<Page<Comment>>

    suspend fun like(slug: String): ApiResult<Unit>

    suspend fun unlike(slug: String): ApiResult<Unit>

    suspend fun favorite(slug: String): ApiResult<Unit>

    suspend fun unfavorite(slug: String): ApiResult<Unit>

    suspend fun follow(slug: String): ApiResult<Unit>

    suspend fun unfollow(slug: String): ApiResult<Unit>

    suspend fun likeComment(slug: String, commentUuid: String): ApiResult<Unit>

    suspend fun unlikeComment(slug: String, commentUuid: String): ApiResult<Unit>

    suspend fun createComment(
        slug: String,
        content: String,
        parent: String? = null,
        imageUuids: List<String> = emptyList(),
    ): ApiResult<Unit>

    suspend fun createPost(post: NewPost): ApiResult<Unit>

    suspend fun votePoll(pollUuid: String, option: Int): ApiResult<Unit>

    suspend fun editPost(slug: String, post: NewPost): ApiResult<Unit>

    suspend fun editComment(
        slug: String,
        commentUuid: String,
        content: String,
        parent: String? = null,
        imageUuids: List<String> = emptyList(),
        replaceImages: Boolean = false,
    ): ApiResult<Unit>

    suspend fun deletePost(slug: String): ApiResult<Unit>

    suspend fun deleteComment(slug: String, commentUuid: String): ApiResult<Unit>

    suspend fun uploadImage(
        bytes: ByteArray,
        filename: String,
        mime: String,
        target: UploadTarget = UploadTarget.Post,
    ): ApiResult<UploadedImage>
}

internal class HejtoPostRepository(private val api: HejtoApi) : PostRepository {

    override suspend fun feed(query: FeedQuery): ApiResult<Page<Post>> =
        api.getPage("/posts", query.toQueryParameters(), Post.serializer(), AuthMode.IfAvailable)

    override suspend fun searchPosts(query: PostSearchQuery): ApiResult<Page<Post>> {
        if (!query.longEnough) {
            return ApiResult.Err(ApiError.Validation("the search phrase is shorter than ${PostSearchQuery.MIN_LENGTH} characters"))
        }
        return api.getPage("/search", query.toQueryParameters(), Post.serializer(), AuthMode.IfAvailable)
    }

    override suspend fun similar(
        slug: String,
        showNsfw: Boolean?,
        showControversial: Boolean?,
        showWarContent: Boolean?,
    ): ApiResult<List<Post>> {
        val path = apiPath("posts", slug, "similar") ?: return PATH_REJECTED
        val query = buildList {
            showNsfw?.let { add("showNsfw" to if (it) "1" else "0") }
            showControversial?.let { add("showControversial" to if (it) "1" else "0") }
            showWarContent?.let { add("showWarContent" to if (it) "1" else "0") }
        }

        return when (val raw = api.get(path, query, JsonElement.serializer(), AuthMode.IfAvailable)) {
            is ApiResult.Err -> raw
            is ApiResult.Ok -> {
                val items = (raw.value as? JsonObject)?.get("items") ?: return ApiResult.Ok(emptyList())
                try {
                    ApiResult.Ok(HejtoJson.default.decodeFromJsonElement(LenientListSerializer(Post.serializer()), items))
                } catch (e: SerializationException) {
                    ApiResult.Err(ApiError.Decoding("/items", e.message.orEmpty()))
                }
            }
        }
    }

    override suspend fun post(slug: String): ApiResult<Post> {
        val path = apiPath("posts", slug) ?: return PATH_REJECTED
        return api.get(path, deserializer = Post.serializer(), authMode = AuthMode.IfAvailable)
    }

    override suspend fun comments(slug: String, page: Int, order: CommentOrder, pageSize: Int): ApiResult<Page<Comment>> {
        val path = apiPath("posts", slug, "comments") ?: return PATH_REJECTED
        val query = listOf(
            "orderBy" to order.orderBy,
            "orderDir" to order.orderDir,
            "page" to page.coerceAtLeast(1).toString(),
            "limit" to pageSize.coerceAtLeast(1).toString(),
        )
        return api.getPage(path, query, Comment.serializer(), AuthMode.IfAvailable).map { it.withReplyParents() }
    }

    override suspend fun userComments(username: String, page: Int, order: ProfileOrder, pageSize: Int): ApiResult<Page<Comment>> {
        val name = cleanUsernameOrNull(username) ?: return ApiResult.Err(ApiError.Validation("not a username"))
        val query = listOf(
            "author" to name,
            "orderDir" to order.orderDir,
            "page" to page.coerceAtLeast(1).toString(),
            "limit" to pageSize.coerceIn(1, ProfileContent.MAX_COMMENTS_PAGE_SIZE).toString(),
        )
        return api.getPage("/post-comments", query, Comment.serializer(), AuthMode.IfAvailable)
    }

    override suspend fun like(slug: String) = api.write(HttpMethod.Post, "posts", slug, "likes")

    override suspend fun unlike(slug: String) = api.write(HttpMethod.Delete, "posts", slug, "likes")

    override suspend fun favorite(slug: String) = api.write(HttpMethod.Post, "posts", slug, "favorites")

    override suspend fun unfavorite(slug: String) = api.write(HttpMethod.Delete, "posts", slug, "favorites")

    override suspend fun follow(slug: String) = api.write(HttpMethod.Post, "posts", slug, "follows")

    override suspend fun unfollow(slug: String) = api.write(HttpMethod.Delete, "posts", slug, "follows")

    override suspend fun likeComment(slug: String, commentUuid: String) =
        api.write(HttpMethod.Post, "posts", slug, "comments", commentUuid, "likes")

    override suspend fun unlikeComment(slug: String, commentUuid: String) =
        api.write(HttpMethod.Delete, "posts", slug, "comments", commentUuid, "likes")

    override suspend fun createComment(
        slug: String,
        content: String,
        parent: String?,
        imageUuids: List<String>,
    ): ApiResult<Unit> {
        val path = apiPath("posts", slug, "comments") ?: return PATH_REJECTED
        val body = buildJsonObject {
            put("content", content)
            if (imageUuids.isNotEmpty()) put("images", imagesJson(imageUuids))
            parent?.takeIf { it.isNotBlank() }?.let { put("parent", it) }
        }
        return api.callNoContent(HttpMethod.Post, path, jsonBody = body, authMode = AuthMode.Required)
    }

    override suspend fun createPost(post: NewPost): ApiResult<Unit> {

        if (post.community.isBlank()) return ApiResult.Err(ApiError.Validation("community is required", mapOf("community" to emptyList())))
        (post as? NewPost.Discussion)?.poll?.problem()?.let { return ApiResult.Err(ApiError.Validation("the poll is not valid: $it", mapOf("poll" to emptyList()))) }
        val first = api.callNoContent(HttpMethod.Post, "/posts", jsonBody = post.toJson(), authMode = AuthMode.Required)

        val error = (first as? ApiResult.Err)?.error
        if (error is ApiError.Validation && error.fields.keys.any { it == "video" || it.startsWith("video.") || it.startsWith("video[") }) {
            return api.callNoContent(HttpMethod.Post, "/posts", jsonBody = post.toJson(emptyVideo = true), authMode = AuthMode.Required)
        }
        return first
    }

    override suspend fun votePoll(pollUuid: String, option: Int): ApiResult<Unit> {
        val path = apiPath("polls", pollUuid, "votes") ?: return PATH_REJECTED
        if (option < 1) return ApiResult.Err(ApiError.Validation("the poll option is not a number from 1"))
        return api.callNoContent(HttpMethod.Post, path, jsonBody = buildJsonObject { put("option", option) }, authMode = AuthMode.Required)
    }

    override suspend fun editPost(slug: String, post: NewPost): ApiResult<Unit> {
        val path = apiPath("posts", slug) ?: return PATH_REJECTED
        if (post is NewPost.Discussion && post.content.isBlank()) return ApiResult.Err(ApiError.Validation("the post text is empty"))

        val body = if (post is NewPost.Discussion) post.copy(poll = null) else post
        return api.callNoContent(HttpMethod.Put, path, jsonBody = body.toJson(), authMode = AuthMode.Required)
    }

    override suspend fun editComment(
        slug: String,
        commentUuid: String,
        content: String,
        parent: String?,
        imageUuids: List<String>,
        replaceImages: Boolean,
    ): ApiResult<Unit> {
        val path = apiPath("posts", slug, "comments", commentUuid) ?: return PATH_REJECTED
        if (content.isBlank() && imageUuids.isEmpty()) return ApiResult.Err(ApiError.Validation("the comment text is empty"))
        val body = buildJsonObject {
            put("content", content)
            if (imageUuids.isNotEmpty() || replaceImages) put("images", imagesJson(imageUuids))
            parent?.takeIf { it.isNotBlank() }?.let { put("parent", it) }
        }
        return api.callNoContent(HttpMethod.Put, path, jsonBody = body, authMode = AuthMode.Required)
    }

    override suspend fun deletePost(slug: String) = api.write(HttpMethod.Delete, "posts", slug)

    override suspend fun deleteComment(slug: String, commentUuid: String) = api.write(HttpMethod.Delete, "posts", slug, "comments", commentUuid)

    override suspend fun uploadImage(bytes: ByteArray, filename: String, mime: String, target: UploadTarget): ApiResult<UploadedImage> {
        if (bytes.isEmpty()) return ApiResult.Err(ApiError.Validation("the image is empty"))
        val contentType = imageContentType(mime) ?: return ApiResult.Err(ApiError.Validation("only image files can be uploaded"))
        return api.upload(
            path = "/uploads",
            query = listOf("target" to target.wire),
            part = UploadPart(fieldName = "image", filename = filename, contentType = contentType, bytes = bytes),
            authMode = AuthMode.Required,
            deserializer = UploadedImage.serializer(),
        )
    }

    private fun Page<Comment>.withReplyParents(): Page<Comment> = copy(embedded = Embedded(items.map { it.withReplyParents() }))

    private fun Comment.withReplyParents(): Comment =
        copy(replies = replies.map { reply -> reply.copy(parent = reply.parent ?: uuid).withReplyParents() })

    private fun imageContentType(mime: String): ContentType? {
        val parsed = try {
            ContentType.parse(mime.trim())
        } catch (e: Exception) {
            return null
        }
        if (!parsed.contentType.equals("image", ignoreCase = true)) return null
        if (parsed.contentSubtype.isBlank() || parsed.contentSubtype == "*") return null
        return ContentType(parsed.contentType.lowercase(), parsed.contentSubtype.lowercase())
    }
}
