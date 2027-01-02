import Foundation

public enum FeedSorting: String, CaseIterable, Equatable, Sendable {
    case hot, newest, mostLiked, mostCommented

    public var title: String {
        switch self {
        case .hot: return "Gorące"
        case .newest: return "Najnowsze"
        case .mostLiked: return "Najlepsze"
        case .mostCommented: return "Komentowane"
        }
    }
}

public enum FeedPeriod: String, CaseIterable, Equatable, Sendable {
    case hours3, hours6, hours12, hours24, week, month, all

    public var title: String {
        switch self {
        case .hours3: return "3 godz."
        case .hours6: return "6 godz."
        case .hours12: return "12 godz."
        case .hours24: return "Dzień"
        case .week: return "Tydzień"
        case .month: return "Miesiąc"
        case .all: return "Wszystko"
        }
    }
}

public enum CommentOrdering: String, CaseIterable, Equatable, Sendable {
    case oldest, newest, mostLiked

    public var title: String {
        switch self {
        case .oldest: return "Najstarsze"
        case .newest: return "Najnowsze"
        case .mostLiked: return "Najlepsze"
        }
    }
}

public struct FeedRequest: Equatable, Sendable {
    public var sorting: FeedSorting
    public var period: FeedPeriod
    public var tags: [String]
    public var community: String?
    public var page: Int
    public var pageSize: Int

    public init(sorting: FeedSorting = .newest, period: FeedPeriod = .all, tags: [String] = [], community: String? = nil, page: Int = 1, pageSize: Int = 20) {
        self.sorting = sorting
        self.period = period
        self.tags = tags
        self.community = community
        self.page = page
        self.pageSize = pageSize
    }
}

public struct FeedPage: Equatable, Sendable {
    public var items: [PostSummary]
    public var page: Int
    public var hasNext: Bool

    public init(items: [PostSummary], page: Int, hasNext: Bool) {
        self.items = items
        self.page = page
        self.hasNext = hasNext
    }
}

public struct CommentPage: Equatable, Sendable {
    public var items: [CommentNode]
    public var page: Int
    public var hasNext: Bool
    public var total: Int

    public init(items: [CommentNode], page: Int, hasNext: Bool, total: Int) {
        self.items = items
        self.page = page
        self.hasNext = hasNext
        self.total = total
    }
}
