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
    public var communitySlug: String?
    public var poll: PollInfo?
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
        communitySlug: String? = nil,
        poll: PollInfo? = nil,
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
        self.communitySlug = communitySlug
        self.poll = poll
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

public struct PollOptionInfo: Equatable, Hashable, Sendable {
    public var title: String
    public var num: Int
    public var numVotes: Int

    public init(title: String, num: Int, numVotes: Int = 0) {
        self.title = title
        self.num = num
        self.numVotes = numVotes
    }
}

public struct PollInfo: Equatable, Hashable, Sendable {
    public var uuid: String
    public var title: String
    public var options: [PollOptionInfo]
    public var totalVotes: Int
    public var userVote: Int?
    public var isClosed: Bool

    public init(uuid: String, title: String = "", options: [PollOptionInfo], totalVotes: Int? = nil, userVote: Int? = nil, isClosed: Bool = false) {
        self.uuid = uuid
        self.title = title
        self.options = options
        self.totalVotes = totalVotes ?? options.reduce(0) { $0 + $1.numVotes }
        self.userVote = userVote
        self.isClosed = isClosed
    }

    public var hasVoted: Bool { userVote != nil }

    public var showsResults: Bool { hasVoted || isClosed }

    public func share(of option: PollOptionInfo) -> Double {
        guard totalVotes > 0 else { return 0 }
        return min(1, max(0, Double(option.numVotes) / Double(totalVotes)))
    }

    public func voted(_ num: Int) -> PollInfo {
        guard !hasVoted, options.contains(where: { $0.num == num }) else { return self }
        var copy = self
        copy.options = options.map { option in
            guard option.num == num else { return option }
            var updated = option
            updated.numVotes += 1
            return updated
        }
        copy.totalVotes = totalVotes + 1
        copy.userVote = num
        return copy
    }
}
