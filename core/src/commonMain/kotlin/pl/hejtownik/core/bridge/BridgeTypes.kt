package pl.hejtownik.core.bridge

import pl.hejtownik.core.model.Comment
import pl.hejtownik.core.model.Post


enum class BridgeSessionKind { Unknown, LoggedOut, LoggedIn }

enum class BridgeLoginFailure { InvalidCredentials, FlowChanged, BotProtection, RateLimited, Network }

class BridgeSession(
    val kind: BridgeSessionKind,
    val username: String?,
    val logoutReason: BridgeLoginFailure?,
)

class BridgeLoginResult(val ok: Boolean, val failure: BridgeLoginFailure?)

enum class BridgeErrorKind { Unauthorized, Forbidden, NotFound, Conflict, Locked, RateLimited, Validation, Server, Network, LoginFailed, Decoding }

class BridgeError(val kind: BridgeErrorKind, val detail: String?)

class BridgeFeedPage(val items: List<Post>, val page: Int, val hasNext: Boolean)

class BridgeFeedResult(val page: BridgeFeedPage?, val error: BridgeError?)

class BridgePostResult(val post: Post?, val error: BridgeError?)

class BridgeCommentPage(val items: List<Comment>, val page: Int, val hasNext: Boolean, val total: Int)

class BridgeCommentsResult(val page: BridgeCommentPage?, val error: BridgeError?)

class BridgeWriteResult(val error: BridgeError?) {
    val ok: Boolean get() = error == null
}

class BridgeCommunity(val slug: String, val name: String)

class BridgeCommunitiesResult(val items: List<BridgeCommunity>, val hasNext: Boolean, val error: BridgeError?)

class BridgeNotification(
    val uuid: String,
    val type: String,
    val excerpt: String,
    val senderName: String?,
    val senderAvatarUrls: Map<String, String>,
    val createdAtMillis: Long,
    val isRead: Boolean,
    val resourceName: String?,
    val resourceAction: String?,
    val postSlug: String?,
)

class BridgeNotificationsResult(val items: List<BridgeNotification>, val page: Int, val hasNext: Boolean, val error: BridgeError?)

class BridgeProfile(
    val username: String,
    val about: String?,
    val city: String?,
    val rank: String?,
    val rankColorHex: String?,
    val avatarUrls: Map<String, String>,
    val backgroundUrls: Map<String, String>,
    val verified: Boolean,
    val sponsor: Boolean,
    val numFollows: Int,
    val numPosts: Int,
    val numComments: Int,
    val isFollowed: Boolean,
    val isBlocked: Boolean,
    val memberSinceMillis: Long,
)

class BridgeProfileResult(val profile: BridgeProfile?, val error: BridgeError?)

class BridgeUsersResult(val items: List<BridgeProfile>, val hasNext: Boolean, val error: BridgeError?)

class BridgeTag(val name: String, val numPosts: Int, val numFollows: Int, val isFollowed: Boolean, val isBlocked: Boolean)

class BridgeTagsResult(val items: List<BridgeTag>, val hasNext: Boolean, val error: BridgeError?)

class BridgePollOption(val title: String, val num: Int, val numVotes: Int)

class BridgePoll(
    val uuid: String,
    val title: String,
    val options: List<BridgePollOption>,
    val totalVotes: Int,
    val userVote: Int,
    val isClosed: Boolean,
)

class BridgeCommunityInfo(
    val slug: String,
    val name: String,
    val about: String?,
    val numMembers: Int,
    val numPosts: Int,
    val isMember: Boolean,
    val avatarUrls: Map<String, String>,
)

class BridgeCommunityResult(val community: BridgeCommunityInfo?, val error: BridgeError?)

class BridgeUploadResult(val uuid: String?, val error: BridgeError?)
