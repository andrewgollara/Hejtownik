package pl.hejtownik.core.bridge

import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.auth.LoginError
import pl.hejtownik.core.auth.LoginResult
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.model.Comment
import pl.hejtownik.core.model.Community
import pl.hejtownik.core.model.Notification
import pl.hejtownik.core.model.Poll
import pl.hejtownik.core.model.Tag
import pl.hejtownik.core.model.UploadedImage
import pl.hejtownik.core.model.UserProfile
import pl.hejtownik.core.model.Post

internal fun SessionState.toBridge(): BridgeSession = when (this) {
    SessionState.Unknown -> BridgeSession(BridgeSessionKind.Unknown, username = null, logoutReason = null)
    is SessionState.LoggedOut -> BridgeSession(BridgeSessionKind.LoggedOut, username = null, logoutReason = reason?.toBridge())
    is SessionState.LoggedIn -> BridgeSession(BridgeSessionKind.LoggedIn, username = username, logoutReason = null)
}

internal fun LoginError.toBridge(): BridgeLoginFailure = when (this) {
    LoginError.InvalidCredentials -> BridgeLoginFailure.InvalidCredentials
    is LoginError.FlowChanged -> BridgeLoginFailure.FlowChanged
    LoginError.BotProtection -> BridgeLoginFailure.BotProtection
    is LoginError.RateLimited -> BridgeLoginFailure.RateLimited
    is LoginError.Network -> BridgeLoginFailure.Network
}

internal fun LoginResult.toBridge(): BridgeLoginResult = when (this) {
    is LoginResult.Ok -> BridgeLoginResult(ok = true, failure = null)
    is LoginResult.Err -> BridgeLoginResult(ok = false, failure = error.toBridge())
}

internal fun ApiError.toBridge(): BridgeError = when (this) {
    ApiError.Unauthorized -> BridgeError(BridgeErrorKind.Unauthorized, null)
    ApiError.Forbidden -> BridgeError(BridgeErrorKind.Forbidden, null)
    ApiError.NotFound -> BridgeError(BridgeErrorKind.NotFound, null)
    ApiError.Conflict -> BridgeError(BridgeErrorKind.Conflict, null)
    ApiError.Locked -> BridgeError(BridgeErrorKind.Locked, null)
    is ApiError.RateLimited -> BridgeError(BridgeErrorKind.RateLimited, null)
    is ApiError.Validation -> BridgeError(BridgeErrorKind.Validation, detail)
    is ApiError.Server -> BridgeError(BridgeErrorKind.Server, "HTTP $status")

    is ApiError.Network -> BridgeError(BridgeErrorKind.Network, null)
    is ApiError.LoginFailed -> BridgeError(BridgeErrorKind.LoginFailed, kind::class.simpleName)
    is ApiError.Decoding -> BridgeError(BridgeErrorKind.Decoding, path)
    ApiError.Challenge -> BridgeError(BridgeErrorKind.Server, null)
}

internal fun ApiResult<Page<Post>>.toFeedResult(): BridgeFeedResult = when (this) {
    is ApiResult.Ok -> BridgeFeedResult(BridgeFeedPage(value.items, value.page, value.hasNext), null)
    is ApiResult.Err -> BridgeFeedResult(null, error.toBridge())
}

internal fun ApiResult<Post>.toPostResult(): BridgePostResult = when (this) {
    is ApiResult.Ok -> BridgePostResult(value, null)
    is ApiResult.Err -> BridgePostResult(null, error.toBridge())
}

internal fun ApiResult<Page<Comment>>.toCommentsResult(): BridgeCommentsResult = when (this) {
    is ApiResult.Ok -> BridgeCommentsResult(BridgeCommentPage(value.items, value.page, value.hasNext, value.total), null)
    is ApiResult.Err -> BridgeCommentsResult(null, error.toBridge())
}

internal fun ApiResult<Unit>.toWriteResult(): BridgeWriteResult = when (this) {
    is ApiResult.Ok -> BridgeWriteResult(null)
    is ApiResult.Err -> BridgeWriteResult(error.toBridge())
}

internal fun ApiResult<Page<Community>>.toCommunitiesResult(): BridgeCommunitiesResult = when (this) {
    is ApiResult.Ok -> BridgeCommunitiesResult(value.items.map { BridgeCommunity(it.slug, it.name) }, value.hasNext, null)
    is ApiResult.Err -> BridgeCommunitiesResult(emptyList(), false, error.toBridge())
}

internal fun Notification.toBridge(): BridgeNotification = BridgeNotification(
    uuid = uuid,
    type = type,
    excerpt = excerpt.orEmpty(),
    senderName = sender?.username,
    senderAvatarUrls = sender?.avatar?.urls.orEmpty(),
    createdAtMillis = createdAt.toEpochMilliseconds(),
    isRead = isRead,
    resourceName = resourceName,
    resourceAction = resourceAction,
    postSlug = postSlug(),
)

internal fun ApiResult<Page<Notification>>.toNotificationsResult(): BridgeNotificationsResult = when (this) {
    is ApiResult.Ok -> BridgeNotificationsResult(value.items.map { it.toBridge() }, value.page, value.hasNext, null)
    is ApiResult.Err -> BridgeNotificationsResult(emptyList(), 1, false, error.toBridge())
}

internal fun UserProfile.toBridge(): BridgeProfile = BridgeProfile(
    username = username,
    about = description?.takeIf { it.isNotBlank() },
    city = city?.takeIf { it.isNotBlank() },
    rank = rank,
    rankColorHex = rankColor,
    avatarUrls = avatar?.urls.orEmpty(),
    backgroundUrls = background?.urls.orEmpty(),
    verified = verified,
    sponsor = sponsor,
    numFollows = numFollows,
    numPosts = numPosts,
    numComments = numComments,
    isFollowed = isFollowed,
    isBlocked = isBlocked,
    memberSinceMillis = createdAt?.toEpochMilliseconds() ?: 0L,
)

internal fun ApiResult<UserProfile>.toProfileResult(): BridgeProfileResult = when (this) {
    is ApiResult.Ok -> BridgeProfileResult(value.toBridge(), null)
    is ApiResult.Err -> BridgeProfileResult(null, error.toBridge())
}

internal fun ApiResult<Page<UserProfile>>.toUsersResult(): BridgeUsersResult = when (this) {
    is ApiResult.Ok -> BridgeUsersResult(value.items.map { it.toBridge() }, value.hasNext, null)
    is ApiResult.Err -> BridgeUsersResult(emptyList(), false, error.toBridge())
}

internal fun ApiResult<Page<Tag>>.toTagsResult(): BridgeTagsResult = when (this) {
    is ApiResult.Ok -> BridgeTagsResult(value.items.map { BridgeTag(it.name, it.numPosts, it.numFollows, it.isFollowed, it.isBlocked) }, value.hasNext, null)
    is ApiResult.Err -> BridgeTagsResult(emptyList(), false, error.toBridge())
}

internal fun Poll.toBridge(): BridgePoll = BridgePoll(
    uuid = uuid,
    title = title,
    options = options.map { BridgePollOption(it.title, it.num, it.numVotes) },
    totalVotes = totalVotes,
    userVote = userVote ?: 0,
    isClosed = isClosed,
)

internal fun Community.toBridgeInfo(): BridgeCommunityInfo = BridgeCommunityInfo(
    slug = slug,
    name = name,
    about = description?.takeIf { it.isNotBlank() },
    numMembers = numMembers,
    numPosts = numPosts,
    isMember = isMember,
    avatarUrls = avatar?.urls.orEmpty(),
)

internal fun ApiResult<Community>.toCommunityResult(): BridgeCommunityResult = when (this) {
    is ApiResult.Ok -> BridgeCommunityResult(value.toBridgeInfo(), null)
    is ApiResult.Err -> BridgeCommunityResult(null, error.toBridge())
}

internal fun ApiResult<UploadedImage>.toUploadResult(): BridgeUploadResult = when (this) {
    is ApiResult.Ok -> BridgeUploadResult(value.uuid, null)
    is ApiResult.Err -> BridgeUploadResult(null, error.toBridge())
}
