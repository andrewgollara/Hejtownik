import Foundation
import Observation

public enum SearchMode: String, CaseIterable, Sendable {
    case posts, users, tags

    public var title: String {
        switch self {
        case .posts: return "Wpisy"
        case .users: return "Osoby"
        case .tags: return "Tagi"
        }
    }
}

@Observable @MainActor
public final class SearchModel {
    public var mode: SearchMode = .posts
    public var query = ""
    public private(set) var posts: [PostSummary] = []
    public private(set) var users: [ProfileInfo] = []
    public private(set) var tags: [TagInfo] = []
    public private(set) var state: ListState = .idle
    public private(set) var actionError: AppError?

    public static let minLength = 2

    private let social: SocialClient
    private let session: SessionClient
    private var generation = 0
    private(set) var task: Task<Void, Never>?

    public init(social: SocialClient, session: SessionClient) {
        self.social = social
        self.session = session
    }

    public var trimmed: String { query.trimmingCharacters(in: .whitespacesAndNewlines) }
    public var tooShort: Bool { mode != .tags && trimmed.count < SearchModel.minLength }
    public var isLoggedIn: Bool { session.current.isLoggedIn }

    public var isEmptyResult: Bool {
        guard state == .loaded else { return false }
        switch mode {
        case .posts: return posts.isEmpty
        case .users: return users.isEmpty
        case .tags: return tags.isEmpty
        }
    }

    public func search() {
        generation += 1
        let mine = generation
        let text = trimmed
        let current = mode
        if current != .tags && text.count < SearchModel.minLength {
            state = .idle
            posts = []
            users = []
            return
        }
        state = .loading
        task = Task { [weak self] in
            guard let self else { return }
            switch current {
            case .posts:
                let result = await self.social.searchPosts(query: text, page: 1)
                guard mine == self.generation else { return }
                self.finish(result.map { self.posts = $0.items })
            case .users:
                let result = await self.social.searchUsers(query: text, page: 1)
                guard mine == self.generation else { return }
                self.finish(result.map { self.users = $0 })
            case .tags:
                let result = await self.social.tags(query: text.isEmpty ? nil : text, page: 1)
                guard mine == self.generation else { return }
                self.finish(result.map { self.tags = $0 })
            }
        }
    }

    private func finish(_ result: Result<Void, AppError>) {
        switch result {
        case .success: state = .loaded
        case .failure(let error): state = .failed(error)
        }
    }

    public func toggleTag(_ tag: TagInfo, onRequireLogin: () -> Void) {
        guard session.current.isLoggedIn else { onRequireLogin(); return }
        let wanted = !tag.isFollowed
        setTag(tag.name, followed: wanted)
        Task { [weak self] in
            guard let self else { return }
            if case .failure(let error) = await self.social.setFollowTag(name: tag.name, wanted), !(wanted ? error == .conflict : error == .notFound) {
                self.setTag(tag.name, followed: !wanted)
                self.actionError = error
            }
        }
    }

    private func setTag(_ name: String, followed: Bool) {
        tags = tags.map { item in
            guard item.name == name else { return item }
            var copy = item
            copy.isFollowed = followed
            copy.numFollows = max(0, copy.numFollows + (followed ? 1 : -1))
            return copy
        }
    }
}
