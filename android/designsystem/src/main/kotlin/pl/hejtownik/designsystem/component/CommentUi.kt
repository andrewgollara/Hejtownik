package pl.hejtownik.designsystem.component

const val MaxCommentDepth = 12

const val MaxVisualIndent = 4

data class CommentUi(
    val id: String,
    val authorName: String,
    val authorAvatarUrl: String?,

    val authorSponsor: Boolean = false,
    val authorExSponsor: Boolean = false,

    val authorRank: String? = null,

    val authorRankColorRgb: Int? = null,
    val timeLabel: String,
    val contentMarkdown: String,
    val likeCount: Int,
    val liked: Boolean,
    val depth: Int,
    val replies: List<CommentUi> = emptyList(),
    val replyCount: Int = 0,
    val imageUrls: List<String> = emptyList(),

    val likesEnabled: Boolean = true,

    val moderationNote: String? = null,

    val deletedNotice: String? = null,

    val media: List<MediaUi> = emptyList(),

    val onlyInApp: Boolean = false,
)

data class CommentRowUi(
    val comment: CommentUi,
    val railOwners: List<String>,
    val hasReplies: Boolean,
    val collapsed: Boolean,
    val hiddenReplyCount: Int,
    val parentId: String? = null,
    val parentAuthor: String? = null,
)

fun flattenComments(roots: List<CommentUi>, collapsed: Set<String>): List<CommentRowUi> {
    val rows = ArrayList<CommentRowUi>()

    val pending = ArrayList<Triple<CommentUi, List<String>, CommentUi?>>()
    for (index in roots.indices.reversed()) pending += Triple(roots[index], emptyList(), null)
    while (pending.isNotEmpty()) {
        val (comment, rails, parent) = pending.removeAt(pending.lastIndex)
        val hasReplies = comment.replies.isNotEmpty()
        val isCollapsed = hasReplies && comment.id in collapsed
        rows += CommentRowUi(
            comment = comment,
            railOwners = rails,
            hasReplies = hasReplies,
            collapsed = isCollapsed,
            hiddenReplyCount = if (isCollapsed) comment.replyCount else 0,
            parentId = parent?.id,
            parentAuthor = parent?.authorName,
        )
        if (hasReplies && !isCollapsed) {

            val childRails = if (rails.size < MaxVisualIndent) rails + comment.id else rails
            for (index in comment.replies.indices.reversed()) pending += Triple(comment.replies[index], childRails, comment)
        }
    }
    return rows
}
