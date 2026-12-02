import Foundation

public struct PriceModel: Equatable, Hashable, Sendable {
    public var sale: String?
    public var regular: String?
    public var coupon: String?

    public init(sale: String?, regular: String?, coupon: String?) {
        self.sale = sale
        self.regular = regular
        self.coupon = coupon
    }
}

public struct PostCardModel: Equatable, Hashable, Sendable {
    public var title: String
    public var excerpt: String

    public var titleMaxLines: Int
    public var authorName: String
    public var authorAvatarURL: String?
    public var communityName: String?
    public var timeLabel: String
    public var tags: [String]
    public var likeCount: Int
    public var liked: Bool
    public var likesEnabled: Bool
    public var commentCount: Int
    public var imageURL: String?
    public var kind: PostKind
    public var price: PriceModel?
    public var linkHost: String?

    public var maskReason: String?

    public init(
        title: String,
        excerpt: String,
        titleMaxLines: Int = 3,
        authorName: String,
        authorAvatarURL: String? = nil,
        communityName: String? = nil,
        timeLabel: String,
        tags: [String] = [],
        likeCount: Int = 0,
        liked: Bool = false,
        likesEnabled: Bool = true,
        commentCount: Int = 0,
        imageURL: String? = nil,
        kind: PostKind = .discussion,
        price: PriceModel? = nil,
        linkHost: String? = nil,
        maskReason: String? = nil
    ) {
        self.title = title
        self.excerpt = excerpt
        self.titleMaxLines = titleMaxLines
        self.authorName = authorName
        self.authorAvatarURL = authorAvatarURL
        self.communityName = communityName
        self.timeLabel = timeLabel
        self.tags = tags
        self.likeCount = likeCount
        self.liked = liked
        self.likesEnabled = likesEnabled
        self.commentCount = commentCount
        self.imageURL = imageURL
        self.kind = kind
        self.price = price
        self.linkHost = linkHost
        self.maskReason = maskReason
    }

    public static let placeholder = PostCardModel(
        title: "Tytuł wpisu, który jest wczytywany",
        excerpt: "Treść wpisu pojawi się tutaj za chwilę, kiedy serwer odpowie na zapytanie.",
        authorName: "autor",
        communityName: "Społeczność",
        timeLabel: "teraz",
        tags: ["tag"],
        likeCount: 12,
        commentCount: 3
    )
}
