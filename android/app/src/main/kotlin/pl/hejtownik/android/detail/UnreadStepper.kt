package pl.hejtownik.android.detail

import androidx.compose.runtime.Immutable
import pl.hejtownik.designsystem.component.CommentUi

@Immutable
data class UnreadBarUi(
    val total: Int,
    val remaining: Int,
    val position: Int,
    val canGoBack: Boolean,
    val notFound: Boolean = false,
)

internal class UnreadStepper(val steps: List<String>) {
    private val visited = HashSet<String>()
    private var cursor = -1

    val total: Int get() = steps.size
    val remaining: Int get() = steps.count { it !in visited }

    fun next(): String? {
        if (remaining == 0) return null
        for (offset in 1..steps.size) {
            val candidate = steps[(cursor + offset).mod(steps.size)]
            if (candidate !in visited) return candidate
        }
        return null
    }

    fun previous(): String? = if (cursor > 0) steps[cursor - 1] else null

    fun visit(commentId: String) {
        val index = steps.indexOf(commentId)
        if (index < 0) return
        visited += commentId
        cursor = index
    }

    fun bar(notFound: Boolean = false): UnreadBarUi? =
        if (steps.isEmpty() || (remaining == 0 && !notFound)) null else UnreadBarUi(total, remaining, cursor + 1, canGoBack = cursor > 0, notFound = notFound)
}

internal fun ancestorsOf(roots: List<CommentUi>, id: String): List<String>? {

    val pending = ArrayDeque<Pair<CommentUi, List<String>>>()
    roots.asReversed().forEach { pending.addLast(it to emptyList()) }
    while (pending.isNotEmpty()) {
        val (comment, path) = pending.removeLast()
        if (comment.id == id) return path
        comment.replies.asReversed().forEach { pending.addLast(it to path + comment.id) }
    }
    return null
}
