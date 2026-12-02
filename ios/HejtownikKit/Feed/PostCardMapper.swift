import Foundation

public enum MaskReason: Equatable, Sendable {
    case nsfw, war, controversial, hidden

    public var label: String {
        switch self {
        case .nsfw: return "Treści 18+"
        case .war: return "Treści o wojnie"
        case .controversial: return "Treści kontrowersyjne"
        case .hidden: return "Treść ukryta"
        }
    }
}

public enum PostCardMapper {

    public static let defaultTitleLines = 3

    public static let titleLinesWhenAlone = 8

    public static let excerptScanLimit = 2_000

    public static let excerptMaxChars = 280

    static let imageMinWidth = 720

    static let avatarMinWidth = 128

    static let wordBoundaryReach = 40

    public static func card(for post: PostSummary, now: Date, calendar: Calendar, revealed: Bool) -> PostCardModel {
        let reason = revealed ? nil : maskReason(of: post)
        let masked = reason != nil
        let body = post.excerpt.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? post.contentPlain : post.excerpt
        let deduplicated = excerptAfterTitle(title: post.title, excerpt: body)

        let excerptDroppedAsRepeat = !masked && !body.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty && deduplicated.isEmpty
        return PostCardModel(
            title: TextCleanup.cleanExcerpt(post.title).trimmingCharacters(in: .whitespacesAndNewlines),
            excerpt: masked ? "" : clip(TextCleanup.cleanExcerpt(deduplicated)),
            titleMaxLines: excerptDroppedAsRepeat ? titleLinesWhenAlone : defaultTitleLines,
            authorName: post.author.username,
            authorAvatarURL: httpsURL(ImageVariants.best(in: post.author.avatarURLs, minWidth: avatarMinWidth)),
            communityName: post.communityName,
            timeLabel: RelativeTime.label(createdAt: post.createdAt, now: now, calendar: calendar),
            tags: post.tags,
            likeCount: post.numLikes,
            liked: post.isLiked,
            likesEnabled: post.likesEnabled,
            commentCount: post.numComments,
            imageURL: masked ? nil : firstPictureURL(post.images),
            kind: post.kind,

            price: (post.kind == .offer && !masked) ? price(of: post) : nil,
            linkHost: (post.kind == .link && !masked) ? linkHost(of: post) : nil,
            maskReason: reason?.label
        )
    }

    public static func maskReason(of post: PostSummary) -> MaskReason? {
        if post.nsfw { return .nsfw }
        if post.warContent { return .war }
        if post.controversial { return .controversial }
        if post.masked { return .hidden }
        return nil
    }

    public static func excerptAfterTitle(title: String, excerpt: String) -> String {
        let head = TextCleanup.stripInvisibleChars(title).trimmingCharacters(in: .whitespacesAndNewlines)
        let text = TextCleanup.stripInvisibleChars(String(excerpt.prefix(excerptScanLimit))).trimmingCharacters(in: .whitespacesAndNewlines)

        if head.isEmpty || excerpt.count > excerptScanLimit { return text }
        guard let rest = restAfter(title: head, in: text) else { return text }
        if let first = rest.first, !first.isWhitespace { return text }
        let tail = rest.trimmingCharacters(in: .whitespacesAndNewlines)
        let onlyHashtagsFollow = tail.isEmpty || tail.split(whereSeparator: { $0.isWhitespace }).allSatisfy { $0.count > 1 && $0.hasPrefix("#") }
        return onlyHashtagsFollow ? "" : text
    }

    private static func restAfter(title: String, in text: String) -> Substring? {
        var cursor = text[...]
        for (index, word) in title.split(whereSeparator: { $0.isWhitespace }).enumerated() {
            if index > 0 {
                let skipped = cursor.drop(while: { $0.isWhitespace })
                if skipped.startIndex == cursor.startIndex { return nil }
                cursor = skipped
            }
            guard cursor.hasPrefix(word) else { return nil }
            cursor = cursor.dropFirst(word.count)
        }
        return cursor
    }

    public static func clip(_ text: String, max: Int = excerptMaxChars) -> String {
        guard text.count > max else { return text }
        var end = text.index(text.startIndex, offsetBy: max)
        let reach = min(wordBoundaryReach, max)
        let window = text[text.index(end, offsetBy: -reach)..<end]
        if let space = window.lastIndex(of: " "), space > text.startIndex {
            end = space
        }
        return String(text[..<end]).trimmingCharacters(in: .whitespaces) + "…"
    }

    public static func httpsURL(_ raw: String?) -> String? {
        guard let raw, let safe = SafeExternalURL.validate(raw), safe.hasPrefix("https://") else { return nil }
        return safe
    }

    private static func firstPictureURL(_ images: [RemoteImage]) -> String? {
        guard let picture = images.first(where: { !$0.isVideo }) else { return nil }
        return httpsURL(ImageVariants.best(in: picture.urls, minWidth: imageMinWidth))
    }

    public static func linkHost(of post: PostSummary) -> String? {
        let candidates = (post.link.map { [$0] } ?? []) + post.contentLinkURLs
        for candidate in candidates {
            if let host = host(of: candidate) { return host }
        }
        return nil
    }

    private static func host(of url: String) -> String? {
        guard let safe = SafeExternalURL.validate(url), safe.hasPrefix("http://") || safe.hasPrefix("https://") else { return nil }
        guard let schemeEnd = safe.range(of: "//") else { return nil }
        let authority = safe[schemeEnd.upperBound...].prefix(while: { $0 != "/" && $0 != "?" && $0 != "#" })
        let host: Substring
        if authority.hasPrefix("[") {
            host = authority.prefix(while: { $0 != "]" }) + "]"
        } else {
            host = authority.prefix(while: { $0 != ":" })
        }
        var result = host.lowercased()
        if result.hasPrefix("www.") { result.removeFirst(4) }
        return result.isEmpty ? nil : result
    }

    public static func price(of post: PostSummary) -> PriceModel? {
        let sale = nonEmpty(post.salePrice)
        var regular = nonEmpty(post.regularPrice)
        if regular == sale { regular = nil }
        let coupon = nonEmpty(post.couponCode)
        if sale == nil && regular == nil && coupon == nil { return nil }
        return PriceModel(sale: sale.map(money), regular: regular.map(money), coupon: coupon)
    }

    private static func nonEmpty(_ text: String?) -> String? {
        guard let trimmed = text?.trimmingCharacters(in: .whitespacesAndNewlines), !trimmed.isEmpty else { return nil }
        return trimmed
    }

    private static func money(_ amount: String) -> String {
        isPlainAmount(amount) ? "\(amount) zł" : amount
    }

    private static func isPlainAmount(_ amount: String) -> Bool {
        guard let first = amount.first, first.isASCII, first.isNumber else { return false }
        return amount.allSatisfy { ($0.isASCII && $0.isNumber) || $0.isWhitespace || $0 == "." || $0 == "," }
    }
}
