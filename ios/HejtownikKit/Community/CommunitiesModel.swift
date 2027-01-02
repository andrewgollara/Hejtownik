import Foundation
import Observation

@Observable @MainActor
public final class CommunitiesModel {
    public var query = ""
    public private(set) var items: [CommunityOption] = []
    public private(set) var state: ListState = .idle
    public private(set) var appending = false
    public private(set) var endReached = false

    private let posts: PostsClient
    private var nextPage = 1
    private var generation = 0
    private(set) var task: Task<Void, Never>?

    public init(posts: PostsClient) {
        self.posts = posts
    }

    public var trimmedQuery: String { query.trimmingCharacters(in: .whitespacesAndNewlines) }

    public func load() {
        generation += 1
        let mine = generation
        let text = trimmedQuery
        state = .loading
        appending = false
        endReached = false
        task = Task { [weak self] in
            guard let self else { return }
            let result = await self.posts.communities(query: text.isEmpty ? nil : text, page: 1)
            guard mine == self.generation else { return }
            switch result {
            case .success(let page):
                self.items = page
                self.nextPage = 2
                self.endReached = page.isEmpty
                self.state = .loaded
            case .failure(let error):
                self.items = []
                self.state = .failed(error)
            }
        }
    }

    public func loadNext() {
        guard state == .loaded, !endReached, !appending else { return }
        appending = true
        let mine = generation
        let page = nextPage
        let text = trimmedQuery
        task = Task { [weak self] in
            guard let self else { return }
            let result = await self.posts.communities(query: text.isEmpty ? nil : text, page: page)
            guard mine == self.generation else { return }
            self.appending = false
            switch result {
            case .success(let more):
                let known = Set(self.items.map(\.slug))
                self.items.append(contentsOf: more.filter { !known.contains($0.slug) })
                self.nextPage = page + 1
                self.endReached = more.isEmpty
            case .failure:
                self.endReached = true
            }
        }
    }
}
