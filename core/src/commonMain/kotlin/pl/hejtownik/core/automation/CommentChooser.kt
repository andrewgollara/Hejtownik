package pl.hejtownik.core.automation

import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

data class CommentChoice(val post: AutomationPost, val comment: AutomationComment)

object CommentChooser {

    fun choose(posts: List<AutomationPost>, given: List<CommentLikeRecord>, now: Instant, skip: Set<String> = emptySet()): CommentChoice? {
        val seen = given.mapTo(HashSet()) { it.uuid } + skip.map { it.stored(StoredFields.UUID) }
        val perPost = given.groupingBy { it.postSlug }.eachCount()
        val perAuthor = given.filter { it.at > now - 24.hours }.groupingBy { it.author.lowercase().stored(StoredFields.AUTHOR) }.eachCount()

        val open = posts.withIndex().filter { (_, post) -> !post.own && !post.sensitive && post.likesEnabled && post.commentsEnabled && (perPost[post.slug.stored(StoredFields.SLUG)] ?: 0) < QuestAutomationLimits.MAX_COMMENT_LIKES_PER_POST }

        for ((_, post) in open.sortedBy { (index, post) -> (perPost[post.slug.stored(StoredFields.SLUG)] ?: 0) * LARGE + index }) {
            val comment = post.comments.firstOrNull { fits(it) && it.uuid.stored(StoredFields.UUID) !in seen && (perAuthor[it.author.lowercase().stored(StoredFields.AUTHOR)] ?: 0) < QuestAutomationLimits.MAX_COMMENT_LIKES_PER_AUTHOR_PER_DAY }
            if (comment != null) return CommentChoice(post, comment)
        }
        return null
    }

    private fun fits(c: AutomationComment): Boolean = !c.own && !c.liked && c.likesEnabled && !c.reported && !c.explicit && !c.deleted && !c.blocked

    private const val LARGE = 1_000_000
}
