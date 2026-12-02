import Foundation

public enum PostKind: Equatable, Hashable, Sendable {
    case discussion, article, link, offer
}

public struct RemoteImage: Equatable, Hashable, Sendable {
    public var urls: [String: String]
    public var isVideo: Bool

    public init(urls: [String: String], isVideo: Bool = false) {
        self.urls = urls
        self.isVideo = isVideo
    }
}

public struct AuthorInfo: Equatable, Hashable, Sendable {
    public var username: String
    public var avatarURLs: [String: String]
    public var rank: String?
    public var rankColorHex: String?

    public init(username: String, avatarURLs: [String: String] = [:], rank: String? = nil, rankColorHex: String? = nil) {
        self.username = username
        self.avatarURLs = avatarURLs
        self.rank = rank
        self.rankColorHex = rankColorHex
    }
}

public struct PostSummary: Equatable, Hashable, Identifiable, Sendable {
    public var id: String { slug }

    public var slug: String
    public var uuid: String
    public var title: String
    public var content: String
    public var contentPlain: String
    public var excerpt: String
    public var kind: PostKind
    public var images: [RemoteImage]

    public var link: String?

    public var contentLinkURLs: [String]
    public var regularPrice: String?
    public var salePrice: String?
    public var couponCode: String?
    public var communityName: String?
    public var author: AuthorInfo
    public var tags: [String]
    public var nsfw: Bool
    public var controversial: Bool
    public var warContent: Bool
    public var masked: Bool
    public var numLikes: Int
    public var numComments: Int
    public var isLiked: Bool
    public var likesEnabled: Bool
    public var commentsEnabled: Bool
    public var isFavorited: Bool
    public var isFollowed: Bool
    public var createdAt: Date

    public init(
        slug: String,
        uuid: String? = nil,
        title: String = "",
        content: String = "",
        contentPlain: String = "",
        excerpt: String = "",
        kind: PostKind = .discussion,
        images: [RemoteImage] = [],
        link: String? = nil,
        contentLinkURLs: [String] = [],
        regularPrice: String? = nil,
        salePrice: String? = nil,
        couponCode: String? = nil,
        communityName: String? = nil,
        author: AuthorInfo,
        tags: [String] = [],
        nsfw: Bool = false,
        controversial: Bool = false,
        warContent: Bool = false,
        masked: Bool = false,
        numLikes: Int = 0,
        numComments: Int = 0,
        isLiked: Bool = false,
        likesEnabled: Bool = true,
        commentsEnabled: Bool = true,
        isFavorited: Bool = false,
        isFollowed: Bool = false,
        createdAt: Date
    ) {
        self.slug = slug
        self.uuid = uuid ?? slug
        self.title = title
        self.content = content
        self.contentPlain = contentPlain
        self.excerpt = excerpt
        self.kind = kind
        self.images = images
        self.link = link
        self.contentLinkURLs = contentLinkURLs
        self.regularPrice = regularPrice
        self.salePrice = salePrice
        self.couponCode = couponCode
        self.communityName = communityName
        self.author = author
        self.tags = tags
        self.nsfw = nsfw
        self.controversial = controversial
        self.warContent = warContent
        self.masked = masked
        self.numLikes = numLikes
        self.numComments = numComments
        self.isLiked = isLiked
        self.likesEnabled = likesEnabled
        self.commentsEnabled = commentsEnabled
        self.isFavorited = isFavorited
        self.isFollowed = isFollowed
        self.createdAt = createdAt
    }
}
