import Foundation

public struct NotificationItem: Equatable, Hashable, Identifiable, Sendable {
    public var id: String { uuid }
    public var uuid: String
    public var type: String
    public var excerpt: String
    public var senderName: String?
    public var senderAvatarURLs: [String: String]
    public var createdAt: Date
    public var isRead: Bool
    public var resourceName: String?
    public var resourceAction: String?
    public var postSlug: String?

    public init(uuid: String, type: String = "", excerpt: String = "", senderName: String? = nil, senderAvatarURLs: [String: String] = [:], createdAt: Date, isRead: Bool = false, resourceName: String? = nil, resourceAction: String? = nil, postSlug: String? = nil) {
        self.uuid = uuid
        self.type = type
        self.excerpt = excerpt
        self.senderName = senderName
        self.senderAvatarURLs = senderAvatarURLs
        self.createdAt = createdAt
        self.isRead = isRead
        self.resourceName = resourceName
        self.resourceAction = resourceAction
        self.postSlug = postSlug
    }
}

public struct NotificationPage: Equatable, Sendable {
    public var items: [NotificationItem]
    public var page: Int
    public var hasNext: Bool

    public init(items: [NotificationItem], page: Int, hasNext: Bool) {
        self.items = items
        self.page = page
        self.hasNext = hasNext
    }
}

public struct ProfileInfo: Equatable, Hashable, Identifiable, Sendable {
    public var id: String { username }
    public var username: String
    public var description: String?
    public var city: String?
    public var rank: String?
    public var rankColorHex: String?
    public var avatarURLs: [String: String]
    public var backgroundURLs: [String: String]
    public var verified: Bool
    public var sponsor: Bool
    public var numFollows: Int
    public var numPosts: Int
    public var numComments: Int
    public var isFollowed: Bool
    public var isBlocked: Bool
    public var memberSince: Date?

    public init(username: String, description: String? = nil, city: String? = nil, rank: String? = nil, rankColorHex: String? = nil, avatarURLs: [String: String] = [:], backgroundURLs: [String: String] = [:], verified: Bool = false, sponsor: Bool = false, numFollows: Int = 0, numPosts: Int = 0, numComments: Int = 0, isFollowed: Bool = false, isBlocked: Bool = false, memberSince: Date? = nil) {
        self.username = username
        self.description = description
        self.city = city
        self.rank = rank
        self.rankColorHex = rankColorHex
        self.avatarURLs = avatarURLs
        self.backgroundURLs = backgroundURLs
        self.verified = verified
        self.sponsor = sponsor
        self.numFollows = numFollows
        self.numPosts = numPosts
        self.numComments = numComments
        self.isFollowed = isFollowed
        self.isBlocked = isBlocked
        self.memberSince = memberSince
    }
}

public struct TagInfo: Equatable, Hashable, Identifiable, Sendable {
    public var id: String { name }
    public var name: String
    public var numPosts: Int
    public var numFollows: Int
    public var isFollowed: Bool
    public var isBlocked: Bool

    public init(name: String, numPosts: Int = 0, numFollows: Int = 0, isFollowed: Bool = false, isBlocked: Bool = false) {
        self.name = name
        self.numPosts = numPosts
        self.numFollows = numFollows
        self.isFollowed = isFollowed
        self.isBlocked = isBlocked
    }
}

public struct CommunityInfo: Equatable, Hashable, Identifiable, Sendable {
    public var id: String { slug }
    public var slug: String
    public var name: String
    public var description: String?
    public var numMembers: Int
    public var numPosts: Int
    public var isMember: Bool
    public var avatarURLs: [String: String]

    public init(slug: String, name: String, description: String? = nil, numMembers: Int = 0, numPosts: Int = 0, isMember: Bool = false, avatarURLs: [String: String] = [:]) {
        self.slug = slug
        self.name = name
        self.description = description
        self.numMembers = numMembers
        self.numPosts = numPosts
        self.isMember = isMember
        self.avatarURLs = avatarURLs
    }
}
