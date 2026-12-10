package pl.hejtownik.core.model

const val SITE_COMMENT_DEPTH = 1

data class CommentPlace(val depth: Int, val rootUuid: String)

fun List<Comment>.placeOf(uuid: String): CommentPlace? {
    for (root in this) {
        val pending = ArrayList<Pair<Comment, Int>>()
        pending += root to 0
        while (pending.isNotEmpty()) {
            val (comment, depth) = pending.removeAt(pending.lastIndex)
            if (comment.uuid == uuid) return CommentPlace(depth, root.uuid)
            for (reply in comment.replies) pending += reply to depth + 1
        }
    }
    return null
}

fun List<Comment>.countBelowSiteDepth(): Int {
    var count = 0
    val pending = ArrayList<Pair<Comment, Int>>()
    for (root in this) pending += root to 0
    while (pending.isNotEmpty()) {
        val (comment, depth) = pending.removeAt(pending.lastIndex)
        if (depth > SITE_COMMENT_DEPTH) count++
        for (reply in comment.replies) pending += reply to depth + 1
    }
    return count
}

data class ReplyPlan(val parent: String, val mentionOf: String?) {

    fun textFor(draft: String): String {
        val author = mentionOf ?: return draft
        if (draft.isBlank()) return draft
        val mention = "@$author"
        val startsWithIt = draft.startsWith(mention) && (draft.length == mention.length || !isNameChar(draft[mention.length]))
        return if (startsWithIt) draft else "$mention $draft"
    }

    private fun isNameChar(c: Char): Boolean = c.isLetterOrDigit() || c == '_' || c == '-' || c == '.'
}

fun replyPlan(commentUuid: String, authorName: String, depth: Int, threadRootUuid: String): ReplyPlan =
    if (depth <= 0) ReplyPlan(parent = commentUuid, mentionOf = null) else ReplyPlan(parent = threadRootUuid, mentionOf = authorName)
