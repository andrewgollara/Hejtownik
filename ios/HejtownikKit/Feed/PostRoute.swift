import Foundation

public struct PostRoute: Hashable, Sendable {
    public let slug: String
    public let post: PostSummary?

    public init(slug: String, post: PostSummary? = nil) {
        self.slug = slug
        self.post = post
    }
}
