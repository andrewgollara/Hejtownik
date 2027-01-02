package pl.hejtownik.android.tag

import pl.hejtownik.android.feed.FeedError
import pl.hejtownik.android.feed.PostListState
import pl.hejtownik.android.interact.RelationState
import pl.hejtownik.android.mute.MuteNotice
import pl.hejtownik.core.model.Tag
import pl.hejtownik.core.repo.FeedSort
import pl.hejtownik.core.repo.Period

data class TagHeaderUi(
    val name: String,
    val followers: Int,
    val posts: Int,
    val followedAtLoad: Boolean,
    val nsfw: Boolean,
    val controversial: Boolean,
    val warContent: Boolean,
)

internal fun Tag.toHeaderUi() = TagHeaderUi(
    name = name,
    followers = numFollows.coerceAtLeast(0),
    posts = numPosts.coerceAtLeast(0),
    followedAtLoad = isFollowed,
    nsfw = nsfw,
    controversial = controversial,
    warContent = warContent,
)

sealed interface TagHeaderState {
    data object Loading : TagHeaderState
    data class Content(val tag: TagHeaderUi) : TagHeaderState

    data object NotFound : TagHeaderState
    data class Error(val kind: FeedError) : TagHeaderState
}

data class TagUiState(
    val header: TagHeaderState = TagHeaderState.Loading,
    val relation: RelationState = RelationState(),
    val sort: FeedSort = DefaultSort,
    val period: Period = DefaultPeriod,
    val list: PostListState = PostListState(),
    val muted: Boolean = false,
    val muteNotice: MuteNotice? = null,
) {
    val showsPeriod: Boolean get() = sort != FeedSort.Newest

    val followers: Int?
        get() {
            val tag = (header as? TagHeaderState.Content)?.tag ?: return null
            val shift = (if (relation.followed) 1 else 0) - (if (tag.followedAtLoad) 1 else 0)
            return (tag.followers + shift).coerceAtLeast(0)
        }

    companion object {
        val DefaultSort: FeedSort = FeedSort.Newest
        val DefaultPeriod: Period = Period.Hours24
    }
}
