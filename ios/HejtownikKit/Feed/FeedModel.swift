import Foundation
import Observation

public struct FeedItem: Equatable, Identifiable, Sendable {
    public var id: String { slug }
    public let slug: String
    public var card: PostCardModel
    public var post: PostSummary

    public init(slug: String, card: PostCardModel, post: PostSummary) {
        self.slug = slug
        self.card = card
        self.post = post
    }

    func withLike(_ liked: Bool, count: Int) -> FeedItem {
        var copy = self
        copy.card.liked = liked
        copy.card.likeCount = count
        copy.post.isLiked = liked
        copy.post.numLikes = count
        return copy
    }
}

public enum FeedLoadState: Equatable, Sendable {
    case initial
    case content
    case empty
    case error(AppError)
}

@Observable @MainActor
public final class FeedModel {
    public static let pageSize = 20

    public private(set) var items: [FeedItem] = []
    public private(set) var sorting: FeedSorting
    public private(set) var period: FeedPeriod
    public private(set) var tags: [String]
    public private(set) var loadState: FeedLoadState = .initial
    public private(set) var refreshing = false
    public private(set) var appending = false
    public private(set) var endReached = false
    public private(set) var appendError: AppError?
    public private(set) var refreshError: AppError?

    public var showsPeriod: Bool { sorting != .newest }

    private let posts: PostsClient
    private let session: SessionClient
    private let preferences: FeedPreferencesStore
    private let community: String?
    private let now: () -> Date
    private let calendar: Calendar
    private var revealed: Set<String>
    private var seen = Set<String>()
    private var nextPage = 1
    private var generation = 0
    private var likesInFlight = Set<String>()
    private(set) var firstPageTask: Task<Void, Never>?
    private(set) var appendTask: Task<Void, Never>?
    private(set) var likeTasks: [String: Task<Void, Never>] = [:]

    public init(
        posts: PostsClient,
        session: SessionClient,
        preferences: FeedPreferencesStore,
        community: String? = nil,
        now: @escaping () -> Date = { Date() },
        calendar: Calendar = .hejto
    ) {
        self.posts = posts
        self.session = session
        self.preferences = preferences
        self.community = community
        self.now = now
        self.calendar = calendar
        let stored = preferences.load()
        sorting = stored.sorting
        period = stored.period
        tags = FeedModel.cleanTags(stored.tags)
        revealed = Set(stored.revealed)
    }

    public func start() {
        guard loadState == .initial, firstPageTask == nil else { return }
        loadFirstPage(refreshing: false)
    }

    public func refresh() async {
        if refreshing || loadState == .initial { return }
        loadFirstPage(refreshing: true)
        await firstPageTask?.value
    }

    public func loadNext() {
        guard loadState == .content, !endReached, !appending, !refreshing, appendError == nil else { return }
        let requestGeneration = generation
        let page = nextPage
        let request = request(page: page)
        appending = true
        appendTask = Task { [weak self] in
            guard let self else { return }
            let result = await self.posts.feed(request)
            guard requestGeneration == self.generation else { return }
            switch result {
            case .success(let feedPage):
                self.showNextPage(feedPage, number: page)
            case .failure(let error):
                self.appending = false
                self.appendError = error
            }
        }
    }

    public func retry() {
        if case .error = loadState {
            loadFirstPage(refreshing: false)
        } else if appendError != nil {
            appendError = nil
            loadNext()
        } else if refreshError != nil {
            loadFirstPage(refreshing: true)
        }
    }

    private func loadFirstPage(refreshing isRefresh: Bool) {
        appendTask?.cancel()
        firstPageTask?.cancel()
        generation += 1
        let requestGeneration = generation
        if isRefresh {
            refreshing = true
            appending = false
            appendError = nil
            refreshError = nil
        } else {
            items = []
            loadState = .initial
            refreshing = false
            appending = false
            endReached = false
            appendError = nil
            refreshError = nil
        }
        let request = request(page: 1)
        firstPageTask = Task { [weak self] in
            guard let self else { return }
            let result = await self.posts.feed(request)
            guard requestGeneration == self.generation else { return }
            switch result {
            case .success(let feedPage):
                self.showFirstPage(feedPage)
            case .failure(let error):
                self.showFirstPageError(error)
            }
        }
    }

    private func showFirstPage(_ page: FeedPage) {
        seen = []
        let mapped = mapNew(page.items)
        nextPage = 2
        items = mapped
        loadState = mapped.isEmpty ? .empty : .content
        refreshing = false
        appending = false
        endReached = end(of: page)
        appendError = nil
        refreshError = nil
    }

    private func showFirstPageError(_ error: AppError) {
        refreshing = false
        if items.isEmpty {
            loadState = .error(error)
        } else {
            refreshError = error
        }
    }

    private func showNextPage(_ page: FeedPage, number: Int) {
        let added = mapNew(page.items)
        nextPage = number + 1
        items.append(contentsOf: added)
        appending = false
        endReached = end(of: page)
    }

    private func mapNew(_ fetched: [PostSummary]) -> [FeedItem] {
        let timestamp = now()
        var added: [FeedItem] = []
        for post in fetched where seen.insert(post.slug).inserted {
            added.append(item(for: post, now: timestamp, revealed: revealed.contains(post.slug)))
        }
        return added
    }

    private func item(for post: PostSummary, now: Date, revealed: Bool) -> FeedItem {
        FeedItem(slug: post.slug, card: PostCardMapper.card(for: post, now: now, calendar: calendar, revealed: revealed), post: post)
    }

    private func end(of page: FeedPage) -> Bool {
        !page.hasNext || page.items.isEmpty
    }

    private func request(page: Int) -> FeedRequest {
        FeedRequest(
            sorting: sorting,
            period: sorting == .newest ? .all : period,
            tags: tags,
            community: community,
            page: page,
            pageSize: FeedModel.pageSize
        )
    }

    public func relabel() {
        let timestamp = now()
        items = items.map { item in
            let label = RelativeTime.label(createdAt: item.post.createdAt, now: timestamp, calendar: calendar)
            if label == item.card.timeLabel { return item }
            var copy = item
            copy.card.timeLabel = label
            return copy
        }
    }

    public func setSorting(_ value: FeedSorting) {
        guard value != sorting else { return }
        sorting = value
        persist()
        loadFirstPage(refreshing: false)
    }

    public func setPeriod(_ value: FeedPeriod) {
        guard value != period else { return }
        period = value
        persist()
        if sorting != .newest { loadFirstPage(refreshing: false) }
    }

    public func setTags(_ value: [String]) {
        let clean = FeedModel.cleanTags(value)
        guard clean != tags else { return }
        tags = clean
        persist()
        loadFirstPage(refreshing: false)
    }

    public func filterByTag(_ tag: String) {
        setTags([tag])
    }

    public func clearTags() {
        setTags([])
    }

    public static func cleanTags(_ raw: [String]) -> [String] {
        var result: [String] = []
        for entry in raw {
            var name = entry.trimmingCharacters(in: .whitespacesAndNewlines)
            while name.hasPrefix("#") { name.removeFirst() }
            name = name.lowercased()
            guard !name.isEmpty, name.allSatisfy({ $0.isLetter || $0.isNumber || $0 == "_" || $0 == "-" }), !result.contains(name) else { continue }
            result.append(name)
        }
        return result
    }

    public func toggleLike(slug: String, wantsLiked: Bool, onRequireLogin: () -> Void) {
        guard session.current.isLoggedIn else {
            onRequireLogin()
            return
        }
        guard let index = items.firstIndex(where: { $0.slug == slug }) else { return }
        if items[index].card.liked == wantsLiked || likesInFlight.contains(slug) { return }
        likesInFlight.insert(slug)
        let countBefore = items[index].card.likeCount
        update(slug) { $0.withLike(wantsLiked, count: max(0, countBefore + (wantsLiked ? 1 : -1))) }
        likeTasks[slug] = Task { [weak self] in
            guard let self else { return }
            let result: Result<Void, AppError>
            if wantsLiked {
                result = await self.posts.like(slug: slug)
            } else {
                result = await self.posts.unlike(slug: slug)
            }
            self.likesInFlight.remove(slug)
            self.likeTasks[slug] = nil
            if case .failure(let error) = result, !error.leavesItAsWanted(wantsLiked) {
                self.update(slug) { $0.card.liked == wantsLiked ? $0.withLike(!wantsLiked, count: countBefore) : $0 }
            }
        }
    }

    public func reveal(slug: String) {
        guard let index = items.firstIndex(where: { $0.slug == slug }), items[index].card.maskReason != nil else { return }
        revealed.insert(slug)
        persist()
        let post = items[index].post
        items[index] = item(for: post, now: now(), revealed: true)
    }

    private func update(_ slug: String, _ transform: (FeedItem) -> FeedItem) {
        items = items.map { $0.slug == slug ? transform($0) : $0 }
    }

    private func persist() {
        preferences.save(FeedPreferences(sorting: sorting, period: period, tags: tags, revealed: revealed.sorted()))
    }
}

private extension AppError {
    func leavesItAsWanted(_ wantsLiked: Bool) -> Bool {
        wantsLiked ? self == .conflict : self == .notFound
    }
}
