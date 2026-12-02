import Foundation
import Observation

@Observable @MainActor
public final class RootModel {
    public enum Screen: Equatable {

        case splash

        case login(reason: LoginFailure?)

        case main(username: String?)
    }

    public private(set) var session: SessionInfo
    public private(set) var browsingAsGuest: Bool

    private let client: SessionClient
    private let guestStore: GuestFlagStore
    private var observation: SessionObservation?

    public init(client: SessionClient, guestStore: GuestFlagStore) {
        self.client = client
        self.guestStore = guestStore
        session = client.current
        browsingAsGuest = guestStore.load()
    }

    public var screen: Screen {
        switch session.kind {
        case .unknown: return .splash
        case .loggedIn: return .main(username: session.username)
        case .loggedOut: return browsingAsGuest ? .main(username: nil) : .login(reason: session.logoutReason)
        }
    }

    public func start() {
        guard observation == nil else { return }
        observation = client.observe { [weak self] info in
            self?.session = info
        }
    }

    public func stop() {
        observation?.cancel()
        observation = nil
    }

    public func browseAsGuest() {
        browsingAsGuest = true
        guestStore.save(true)
    }

    public func showLogin() {
        browsingAsGuest = false
        guestStore.save(false)
    }

    public func logout() {
        browsingAsGuest = false
        guestStore.save(false)
        let client = self.client
        Task { await client.logout() }
    }
}
