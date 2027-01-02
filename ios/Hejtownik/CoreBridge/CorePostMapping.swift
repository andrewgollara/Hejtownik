import Foundation
import HejtownikKit
import HejtownikCore

extension Date {
    init(epochMillis: Int64) {
        self.init(timeIntervalSince1970: Double(epochMillis) / 1_000.0)
    }
}

extension PostKind {
    init(bridge type: PostType) {
        if type == PostType.article {
            self = .article
        } else if type == PostType.link {
            self = .link
        } else if type == PostType.offer {
            self = .offer
        } else {
            self = .discussion
        }
    }
}

extension RemoteImage {
    init(bridge image: ImageRef) {
        self.init(urls: image.urls, isVideo: (image.type ?? "").lowercased() == "video")
    }
}

extension PollInfo {
    init(bridge poll: BridgePoll) {
        self.init(
            uuid: poll.uuid,
            title: poll.title,
            options: poll.options.map { PollOptionInfo(title: $0.title, num: Int($0.num), numVotes: Int($0.numVotes)) },
            totalVotes: Int(poll.totalVotes),
            userVote: poll.userVote > 0 ? Int(poll.userVote) : nil,
            isClosed: poll.isClosed
        )
    }
}

extension AuthorInfo {
    init(bridge user: UserSummary) {
        self.init(username: user.username, avatarURLs: user.avatar?.urls ?? [:], rank: user.rank, rankColorHex: user.rankColor)
    }
}

extension PostSummary {
    init(bridge post: Post) {
        self.init(
            slug: post.slug,
            uuid: post.uuid,
            title: post.title,
            content: post.content,
            contentPlain: post.contentPlain,
            excerpt: post.excerpt,
            kind: PostKind(bridge: post.type),
            images: post.images.map { RemoteImage(bridge: $0) },
            link: post.link,
            contentLinkURLs: post.contentLinks.map { $0.url },
            regularPrice: post.regularPrice,
            salePrice: post.salePrice,
            couponCode: post.couponCode,
            communityName: post.community?.name,
            communitySlug: post.community?.slug,
            poll: HejtownikIos.shared.pollOf(post: post).map { PollInfo(bridge: $0) },
            author: AuthorInfo(bridge: post.author),
            tags: post.tags.map { $0.name },
            nsfw: post.nsfw,
            controversial: post.controversial,
            warContent: post.warContent,
            masked: post.masked,
            numLikes: Int(post.numLikes),
            numComments: Int(post.numComments),
            isLiked: post.isLiked,
            likesEnabled: post.likesEnabled,
            commentsEnabled: post.commentsEnabled,
            isFavorited: post.isFavorited,
            isFollowed: post.isFollowed,
            createdAt: Date(epochMillis: post.createdAt.toEpochMilliseconds())
        )
    }
}

extension CommentNode {
    init(bridge comment: Comment) {
        self.init(
            uuid: comment.uuid,
            content: comment.content,
            contentPlain: comment.contentPlain,
            author: AuthorInfo(bridge: comment.author),
            createdAt: Date(epochMillis: comment.createdAt.toEpochMilliseconds()),
            numLikes: Int(comment.numLikes),
            isLiked: comment.isLiked,
            likesEnabled: comment.likesEnabled,
            images: comment.images.map { RemoteImage(bridge: $0) },
            replies: comment.replies.map { CommentNode(bridge: $0) }
        )
    }
}

extension AppError {
    init(bridge error: BridgeError?) {
        guard let error else {
            self = .decoding
            return
        }
        let kind = error.kind
        if kind == BridgeErrorKind.unauthorized {
            self = .unauthorized
        } else if kind == BridgeErrorKind.forbidden {
            self = .forbidden
        } else if kind == BridgeErrorKind.notFound {
            self = .notFound
        } else if kind == BridgeErrorKind.conflict {
            self = .conflict
        } else if kind == BridgeErrorKind.locked {
            self = .locked
        } else if kind == BridgeErrorKind.rateLimited {
            self = .rateLimited
        } else if kind == BridgeErrorKind.validation {
            self = .validation
        } else if kind == BridgeErrorKind.server {
            self = .server
        } else if kind == BridgeErrorKind.loginFailed {
            self = .loginFailed
        } else if kind == BridgeErrorKind.decoding {
            self = .decoding
        } else {
            self = .network
        }
    }
}

extension FeedSorting {
    var bridge: FeedSort {
        switch self {
        case .hot: return FeedSort.hot
        case .newest: return FeedSort.newest
        case .mostLiked: return FeedSort.mostLiked
        case .mostCommented: return FeedSort.mostCommented
        }
    }
}

extension FeedPeriod {
    var bridge: Period {
        switch self {
        case .hours3: return Period.hours3
        case .hours6: return Period.hours6
        case .hours12: return Period.hours12
        case .hours24: return Period.hours24
        case .week: return Period.week
        case .month: return Period.month
        case .all: return Period.all
        }
    }
}

extension CommentOrdering {
    var bridge: CommentOrder {
        switch self {
        case .oldest: return CommentOrder.oldest
        case .newest: return CommentOrder.newest
        case .mostLiked: return CommentOrder.mostLiked
        }
    }
}
