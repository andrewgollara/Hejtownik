import Foundation
import Observation

@Observable @MainActor
public final class CommunityModel {
    public let slug: String
    public private(set) var info: CommunityInfo?
    public private(set) var state: ListState = .idle
    public private(set) var actionError: AppError?

    private let posts: PostsClient
    private let session: SessionClient
    private var inFlight = false
    private(set) var task: Task<Void, Never>?

    public init(slug: String, posts: PostsClient, session: SessionClient) {
        self.slug = slug
        self.posts = posts
        self.session = session
    }

    public var isLoggedIn: Bool { session.current.isLoggedIn }

    public func load() {
        guard state != .loading else { return }
        state = .loading
        task = Task { [weak self] in
            guard let self else { return }
            switch await self.posts.community(slug: self.slug) {
            case .success(let loaded):
                self.info = loaded
                self.state = .loaded
            case .failure(let error):
                self.state = .failed(error)
            }
        }
    }

    public func toggleMember(onRequireLogin: () -> Void) {
        guard session.current.isLoggedIn else { onRequireLogin(); return }
        guard !inFlight, var current = info else { return }
        let wanted = !current.isMember
        inFlight = true
        actionError = nil
        current.isMember = wanted
        current.numMembers = max(0, current.numMembers + (wanted ? 1 : -1))
        info = current
        task = Task { [weak self] in
            guard let self else { return }
            let result = await self.posts.setCommunityMember(slug: self.slug, wanted)
            self.inFlight = false
            if case .failure(let error) = result, !(wanted ? error == .conflict : error == .notFound), var rollback = self.info {
                rollback.isMember = !wanted
                rollback.numMembers = max(0, rollback.numMembers + (wanted ? -1 : 1))
                self.info = rollback
                self.actionError = error
            }
        }
    }
}
