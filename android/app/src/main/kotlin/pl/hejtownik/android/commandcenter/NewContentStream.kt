package pl.hejtownik.android.commandcenter

import androidx.compose.runtime.Immutable
import pl.hejtownik.core.livewatch.source.LiveComment
import pl.hejtownik.core.livewatch.source.LiveFlags
import pl.hejtownik.core.livewatch.source.LiveItem
import pl.hejtownik.core.livewatch.source.LivePost
import pl.hejtownik.core.livewatch.FailureKind
import kotlin.time.Duration
import kotlin.time.Instant

@Immutable
data class StreamFilter(val posts: Boolean = true, val comments: Boolean = true, val flaggedOnly: Boolean = false) {
    fun togglePosts(): StreamFilter = copy(posts = !posts)

    fun toggleComments(): StreamFilter = copy(comments = !comments)

    fun toggleFlagged(): StreamFilter = copy(flaggedOnly = !flaggedOnly)
}

@Immutable
data class StreamRow(
    val key: String,
    val isComment: Boolean,
    val at: Instant,
    val author: String,
    val title: String,
    val excerpt: String,
    val flags: LiveFlags,
    val postSlug: String?,
    val commentUuid: String?,
) {
    val flagged: Boolean get() = flags.hasFlag

    override fun toString(): String = "StreamRow(comment=$isComment, flags=$flags)"
}

val LiveFlags.hasFlag: Boolean
    get() = explicitLanguage || nsfw || controversial || warContent || deleted || pendingReports > 0

@Immutable
data class StreamView(
    val rows: List<StreamRow>,
    val pending: Int,
    val shownKeys: List<String>,
)

object NewContentStream {
    const val SHOWN = 15

    fun rows(posts: List<LivePost>, comments: List<LiveComment>, filter: StreamFilter): List<StreamRow> {
        val items = buildList<LiveItem> {
            if (filter.posts) addAll(posts)
            if (filter.comments) addAll(comments)
        }
        return items.map { it.toRow() }.filter { !filter.flaggedOnly || it.flagged }.sortedByDescending { it.at }
    }

    fun view(latest: List<StreamRow>, shown: List<String>, seen: Set<String> = emptySet()): StreamView {
        val byKey = latest.associateBy { it.key }
        val rows = shown.mapNotNull { byKey[it] }
        if (rows.isEmpty()) {
            val first = latest.take(SHOWN)
            return StreamView(first, 0, first.map { it.key })
        }
        val known = shown.toHashSet()
        val floor = rows.minOf { it.at }
        return StreamView(rows, latest.count { it.key !in known && it.at >= floor && it.key !in seen }, shown)
    }

    fun showNew(latest: List<StreamRow>): List<String> = latest.take(SHOWN).map { it.key }

    private fun LiveItem.toRow(): StreamRow = when (this) {
        is LivePost -> StreamRow(key, false, at, author, title, excerpt, flags, slug.takeIf { it.isNotBlank() }, null)
        is LiveComment -> StreamRow(key, true, at, author, postTitle.orEmpty(), excerpt, flags, postSlug, uuid)
        else -> error("W4 shows posts and comments only")
    }
}

@Immutable
data class StreamWidgetView(
    val mode: TileMode,
    val age: Duration?,
    val failure: FailureKind?,
    val postsHidden: Boolean,
    val commentsHidden: Boolean,
)

fun streamWidgetView(posts: TileView, comments: TileView): StreamWidgetView {
    val active = listOf(posts, comments).filter { it.mode != TileMode.Hidden }
    val mode = when {
        active.isEmpty() -> TileMode.Hidden
        active.any { it.mode == TileMode.Loading } -> TileMode.Loading
        active.all { it.mode == TileMode.Error } -> TileMode.Error
        active.any { it.mode == TileMode.Stale || it.mode == TileMode.Error } -> TileMode.Stale
        else -> TileMode.Normal
    }
    return StreamWidgetView(
        mode = mode,
        age = active.mapNotNull { it.age }.maxOrNull(),
        failure = active.firstNotNullOfOrNull { it.failure },
        postsHidden = posts.mode == TileMode.Hidden,
        commentsHidden = comments.mode == TileMode.Hidden,
    )
}
