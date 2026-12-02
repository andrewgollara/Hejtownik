import Foundation

public struct CommentNode: Equatable, Hashable, Identifiable, Sendable {
    public var id: String { uuid }

    public var uuid: String
    public var content: String
    public var contentPlain: String
    public var author: AuthorInfo
    public var createdAt: Date
    public var numLikes: Int
    public var isLiked: Bool
    public var likesEnabled: Bool
    public var images: [RemoteImage]
    public var replies: [CommentNode]

    public init(
        uuid: String,
        content: String = "",
        contentPlain: String = "",
        author: AuthorInfo,
        createdAt: Date,
        numLikes: Int = 0,
        isLiked: Bool = false,
        likesEnabled: Bool = true,
        images: [RemoteImage] = [],
        replies: [CommentNode] = []
    ) {
        self.uuid = uuid
        self.content = content
        self.contentPlain = contentPlain
        self.author = author
        self.createdAt = createdAt
        self.numLikes = numLikes
        self.isLiked = isLiked
        self.likesEnabled = likesEnabled
        self.images = images
        self.replies = replies
    }
}
