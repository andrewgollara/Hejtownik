package pl.hejtownik.core.repo

import kotlinx.coroutines.delay
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.model.Comment
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

enum class EngagedGroup { Commenters, PostLikers, CommentLikers }

enum class EngagedPartial { RequestCap, RateLimited, Failed }

data class EngagedResult(val names: List<String>, val partial: EngagedPartial? = null)

interface EngagedPeopleRepository {

    suspend fun collect(
        slug: String,
        exclude: Collection<String>,
        groups: Set<EngagedGroup>,
        onProgress: (requests: Int) -> Unit = {},
    ): ApiResult<EngagedResult>
}

internal class HejtoEngagedPeopleRepository(
    private val posts: PostRepository,
    private val reactions: ReactionRepository,
    private val maxRequests: Int = MAX_REQUESTS,
    private val rateLimitRetries: Int = RATE_LIMIT_RETRIES,
    private val pause: suspend (Duration) -> Unit = { delay(it) },
) : EngagedPeopleRepository {

    override suspend fun collect(
        slug: String,
        exclude: Collection<String>,
        groups: Set<EngagedGroup>,
        onProgress: (requests: Int) -> Unit,
    ): ApiResult<EngagedResult> {
        val run = Run(exclude, onProgress)
        val likedComments = ArrayList<String>()
        if (EngagedGroup.Commenters in groups || EngagedGroup.CommentLikers in groups) {
            var page = 1
            while (true) {
                val result = run.ask { posts.comments(slug, page, CommentOrder.Oldest, COMMENT_PAGE_SIZE) } ?: break
                for (comment in result.items) walk(comment, EngagedGroup.Commenters in groups, run, likedComments)
                if (!result.hasNext || result.items.isEmpty()) break
                page++
            }
        }
        if (run.stop == null && EngagedGroup.PostLikers in groups) {
            var page = 1
            while (true) {
                val result = run.ask { reactions.postReactions(slug, page) } ?: break
                result.items.forEach { run.add(it.author.username) }
                if (!result.hasNext || result.items.isEmpty()) break
                page++
            }
        }
        if (run.stop == null && EngagedGroup.CommentLikers in groups) {
            for (uuid in likedComments) {
                var page = 1
                while (true) {
                    val result = run.ask { reactions.commentReactions(slug, uuid, page) } ?: break
                    result.items.forEach { run.add(it.author.username) }
                    if (!result.hasNext || result.items.isEmpty()) break
                    page++
                }
                if (run.stop != null) break
            }
        }
        val stop = run.stop
        if (stop != null && !run.answered) return ApiResult.Err(run.lastError ?: ApiError.Server(0))
        return ApiResult.Ok(EngagedResult(run.names(), stop))
    }

    private fun walk(comment: Comment, addAuthor: Boolean, run: Run, likedComments: MutableList<String>) {
        if (!comment.isDeleted) {
            if (addAuthor) run.add(comment.author.username)
            if (comment.numLikes > 0 && comment.likesEnabled) likedComments += comment.uuid
        }
        for (reply in comment.replies) walk(reply, addAuthor, run, likedComments)
    }

    private inner class Run(exclude: Collection<String>, private val onProgress: (Int) -> Unit) {
        private val excluded = exclude.mapTo(HashSet()) { it.lowercase() }
        private val found = LinkedHashMap<String, String>()
        private var requests = 0
        var stop: EngagedPartial? = null
        var answered = false
        var lastError: ApiError? = null

        fun add(name: String) {
            val key = name.lowercase()

            if (USERNAME.matches(name) && key !in excluded && key !in found) found[key] = name
        }

        fun names(): List<String> = found.values.toList()

        suspend fun <T> ask(call: suspend () -> ApiResult<T>): T? {
            var retries = 0
            while (true) {
                if (requests >= maxRequests) {
                    stop = EngagedPartial.RequestCap
                    return null
                }
                requests++
                onProgress(requests)
                when (val result = call()) {
                    is ApiResult.Ok -> {
                        answered = true
                        return result.value
                    }
                    is ApiResult.Err -> {
                        val error = result.error
                        if (error is ApiError.RateLimited && retries < rateLimitRetries) {
                            pause(backoff(retries, error.retryAfter))
                            retries++
                            continue
                        }
                        lastError = error
                        stop = if (error is ApiError.RateLimited) EngagedPartial.RateLimited else EngagedPartial.Failed
                        return null
                    }
                }
            }
        }
    }

    private fun backoff(retry: Int, hint: Duration?): Duration =
        (hint ?: (BACKOFF_BASE * (1 shl retry))).coerceIn(1.seconds, BACKOFF_MAX)

    internal companion object {

        const val MAX_REQUESTS = 200
        const val RATE_LIMIT_RETRIES = 3
        const val COMMENT_PAGE_SIZE = 20
        val USERNAME = Regex("""^[\p{L}\p{N}_.\-]{1,64}$""")
        val BACKOFF_BASE = 2.seconds
        val BACKOFF_MAX = 30.seconds
    }
}

const val DEFAULT_MENTION_LIMIT = 30

fun mentionStrings(names: List<String>, limit: Int = DEFAULT_MENTION_LIMIT): List<String> =
    names.chunked(limit.coerceAtLeast(1)).map { chunk -> chunk.joinToString(" ") { "@$it" } }
