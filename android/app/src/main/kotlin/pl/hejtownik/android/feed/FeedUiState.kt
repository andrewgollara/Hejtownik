package pl.hejtownik.android.feed

import pl.hejtownik.android.community.CommunityPick
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.repo.Period

data class FeedUiState(
    val list: PostListState = PostListState(),
    val view: FeedView = FeedView.Default,
    val period: Period = FeedView.DefaultPeriod,
    val tags: List<String> = emptyList(),
    val community: CommunityPick? = null,
    val typeChoice: FeedTypeFilter? = null,
    val defaultType: FeedTypeFilter = FeedTypeFilter.All,
    val loggedIn: Boolean = false,
) {
    val items: List<FeedItem> get() = list.items
    val loadState: FeedLoadState get() = list.loadState
    val refreshing: Boolean get() = list.refreshing
    val appending: Boolean get() = list.appending
    val endReached: Boolean get() = list.endReached
    val appendError: FeedError? get() = list.appendError
    val refreshError: FeedError? get() = list.refreshError

    val typeFilter: FeedTypeFilter get() = typeChoice ?: if (view.needsLogin) FeedTypeFilter.All else defaultType

    val showsPeriod: Boolean get() = view.periods.isNotEmpty()

    val shownPeriod: Period? get() = view.periodFor(period)

    val loginRequired: Boolean get() = view.needsLogin && !loggedIn

    val shownList: PostListState
        get() = when {
            loginRequired -> PostListState(loadState = FeedLoadState.Empty, endReached = true)
            view == FeedView.Saved -> list.withoutUnsaved()
            else -> list
        }
}

sealed interface FeedLoadState {
    data object Initial : FeedLoadState
    data object Content : FeedLoadState
    data object Empty : FeedLoadState
    data class Error(val kind: FeedError) : FeedLoadState
}

enum class FeedError {
    Network,
    RateLimited,
    Server,
    Decoding,

    Unauthorized,

    Forbidden,

    NotFound,
    Other,

    Challenge,
}

internal fun ApiError.toFeedError(): FeedError = when (this) {
    is ApiError.Network -> FeedError.Network
    is ApiError.RateLimited -> FeedError.RateLimited
    is ApiError.Server -> FeedError.Server
    ApiError.Challenge -> FeedError.Challenge
    is ApiError.Decoding -> FeedError.Decoding
    ApiError.Unauthorized, is ApiError.LoginFailed -> FeedError.Unauthorized
    ApiError.Forbidden -> FeedError.Forbidden
    ApiError.NotFound -> FeedError.NotFound
    ApiError.Conflict, ApiError.Locked, is ApiError.Validation -> FeedError.Other
}
