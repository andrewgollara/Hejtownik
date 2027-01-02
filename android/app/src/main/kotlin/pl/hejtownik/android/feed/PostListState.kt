package pl.hejtownik.android.feed

data class PostListState(
    val items: List<FeedItem> = emptyList(),
    val loadState: FeedLoadState = FeedLoadState.Initial,
    val refreshing: Boolean = false,
    val appending: Boolean = false,
    val endReached: Boolean = false,
    val appendError: FeedError? = null,
    val refreshError: FeedError? = null,
    val mutePaused: Boolean = false,
)

fun PostListState.withoutUnsaved(): PostListState {
    if (loadState != FeedLoadState.Content) return this
    val kept = items.filter { it.card.favorited }
    if (kept.size == items.size) return this
    return copy(items = kept, loadState = if (kept.isEmpty() && endReached) FeedLoadState.Empty else loadState)
}
