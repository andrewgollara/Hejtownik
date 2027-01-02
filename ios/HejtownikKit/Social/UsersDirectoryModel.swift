import Foundation
import Observation

@Observable @MainActor
public final class UsersDirectoryModel {
    public var query = ""
    public var sortByName = false
    public private(set) var users: [ProfileInfo] = []
    public private(set) var state: ListState = .idle
    public private(set) var appending = false
    public private(set) var endReached = false
    public private(set) var appendError: AppError?

    private let social: SocialClient
    private var nextPage = 1
    private var generation = 0
    private(set) var task: Task<Void, Never>?

    public init(social: SocialClient) {
        self.social = social
    }

    public var trimmedQuery: String { query.trimmingCharacters(in: .whitespacesAndNewlines) }

    public func load() {
        generation += 1
        let mine = generation
        let text = trimmedQuery
        let byName = sortByName
        state = .loading
        appending = false
        appendError = nil
        endReached = false
        task = Task { [weak self] in
            guard let self else { return }
            let result = await self.social.users(query: text.isEmpty ? nil : text, sortByName: byName, page: 1)
            guard mine == self.generation else { return }
            switch result {
            case .success(let page):
                self.users = page
                self.nextPage = 2
                self.endReached = page.isEmpty
                self.state = .loaded
            case .failure(let error):
                self.users = []
                self.state = .failed(error)
            }
        }
    }

    public func loadNext() {
        guard state == .loaded, !endReached, !appending, appendError == nil else { return }
        appending = true
        let mine = generation
        let page = nextPage
        let text = trimmedQuery
        let byName = sortByName
        task = Task { [weak self] in
            guard let self else { return }
            let result = await self.social.users(query: text.isEmpty ? nil : text, sortByName: byName, page: page)
            guard mine == self.generation else { return }
            self.appending = false
            switch result {
            case .success(let more):
                let known = Set(self.users.map(\.username))
                self.users.append(contentsOf: more.filter { !known.contains($0.username) })
                self.nextPage = page + 1
                self.endReached = more.isEmpty
            case .failure(let error):
                if error == .notFound {
                    self.endReached = true
                } else {
                    self.appendError = error
                }
            }
        }
    }

    public func retryNext() {
        appendError = nil
        loadNext()
    }
}
