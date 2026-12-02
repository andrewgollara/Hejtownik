import Foundation
import Observation

@Observable @MainActor
public final class ProfileModel {
    public let username: String
    public private(set) var profile: ProfileInfo?
    public private(set) var state: ListState = .idle
    public private(set) var actionError: AppError?

    private let social: SocialClient
    private let session: SessionClient
    private var inFlight = false
    private(set) var task: Task<Void, Never>?

    public init(username: String, social: SocialClient, session: SessionClient) {
        self.username = username
        self.social = social
        self.session = session
    }

    public var isSelf: Bool {
        guard session.current.isLoggedIn, let name = session.current.username else { return false }
        return name.caseInsensitiveCompare(username) == .orderedSame
    }

    public var canInteract: Bool { session.current.isLoggedIn && !isSelf }

    public func load() {
        guard task == nil || state != .loading else { return }
        state = .loading
        task = Task { [weak self] in
            guard let self else { return }
            switch await self.social.profile(username: self.username) {
            case .success(let loaded):
                self.profile = loaded
                self.state = .loaded
            case .failure(let error):
                self.state = .failed(error)
            }
        }
    }

    public func toggleFollow(onRequireLogin: () -> Void) {
        mutate(onRequireLogin: onRequireLogin, read: { $0.isFollowed }, write: { $0.isFollowed = $1 }) { client, name, on in
            await client.setFollowUser(username: name, on)
        }
    }

    public func toggleBlock(onRequireLogin: () -> Void) {
        mutate(onRequireLogin: onRequireLogin, read: { $0.isBlocked }, write: { $0.isBlocked = $1 }) { client, name, on in
            await client.setBlockUser(username: name, on)
        }
    }

    private func mutate(
        onRequireLogin: () -> Void,
        read: (ProfileInfo) -> Bool,
        write: @escaping (inout ProfileInfo, Bool) -> Void,
        call: @escaping (SocialClient, String, Bool) async -> Result<Void, AppError>
    ) {
        guard session.current.isLoggedIn else { onRequireLogin(); return }
        guard !isSelf, !inFlight, var current = profile else { return }
        let wanted = !read(current)
        inFlight = true
        write(&current, wanted)
        profile = current
        task = Task { [weak self] in
            guard let self else { return }
            let result = await call(self.social, self.username, wanted)
            self.inFlight = false
            if case .failure(let error) = result, !(wanted ? error == .conflict : error == .notFound), var rollback = self.profile {
                write(&rollback, !wanted)
                self.profile = rollback
                self.actionError = error
            }
        }
    }
}
