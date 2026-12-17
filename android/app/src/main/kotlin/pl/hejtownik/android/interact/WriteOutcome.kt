package pl.hejtownik.android.interact

import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult

enum class WriteKind {
    Like,
    Unlike,
    CommentLike,
    CommentUnlike,
    Favorite,
    Unfavorite,
    Follow,
    Unfollow,
    Comment,
    Post,
    FollowUser,
    UnfollowUser,
    BlockUser,
    UnblockUser,
    FollowTag,
    UnfollowTag,
    BlockTag,
    UnblockTag,
    MarkAllRead,

    MarkRead,

    DeletePost,

    PollVote,

    JoinCommunity,
    LeaveCommunity,
    DeleteComment,

    Setting,
}

enum class FailureReason { Network, RateLimited, Server, Forbidden, Other }

sealed interface WriteOutcome {
    data object Done : WriteOutcome

    data object LoginNeeded : WriteOutcome

    data class Failed(val reason: FailureReason) : WriteOutcome
}

internal fun ApiResult<Unit>.toOutcome(wantsOn: Boolean): WriteOutcome = when (this) {
    is ApiResult.Ok -> WriteOutcome.Done
    is ApiResult.Err -> when {
        error == ApiError.Conflict && wantsOn -> WriteOutcome.Done
        error == ApiError.NotFound && !wantsOn -> WriteOutcome.Done
        error == ApiError.Unauthorized || error is ApiError.LoginFailed -> WriteOutcome.LoginNeeded
        else -> WriteOutcome.Failed(error.toFailureReason())
    }
}

internal fun ApiResult<*>.toCreateOutcome(): WriteOutcome = when (this) {
    is ApiResult.Ok -> WriteOutcome.Done
    is ApiResult.Err -> when {
        error == ApiError.Unauthorized || error is ApiError.LoginFailed -> WriteOutcome.LoginNeeded
        else -> WriteOutcome.Failed(error.toFailureReason())
    }
}

internal fun ApiError.toFailureReason(): FailureReason = when (this) {
    is ApiError.Network -> FailureReason.Network
    is ApiError.RateLimited -> FailureReason.RateLimited
    is ApiError.Server, ApiError.Challenge -> FailureReason.Server
    ApiError.Forbidden -> FailureReason.Forbidden
    ApiError.Unauthorized, is ApiError.LoginFailed, ApiError.NotFound, ApiError.Conflict, ApiError.Locked,
    is ApiError.Validation, is ApiError.Decoding,
    -> FailureReason.Other
}
