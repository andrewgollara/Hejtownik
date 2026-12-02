import Foundation

public struct CommunityOption: Equatable, Hashable, Identifiable, Sendable {
    public var id: String { slug }
    public var slug: String
    public var name: String

    public init(slug: String, name: String) {
        self.slug = slug
        self.name = name
    }
}

public struct NewPostDraft: Equatable, Sendable {
    public var community: String
    public var title: String?
    public var link: String?
    public var content: String
    public var nsfw: Bool

    public init(community: String, title: String? = nil, link: String? = nil, content: String, nsfw: Bool = false) {
        self.community = community
        self.title = title
        self.link = link
        self.content = content
        self.nsfw = nsfw
    }
}
