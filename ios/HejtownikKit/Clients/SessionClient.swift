import Foundation

public final class SessionObservation {
    private let onCancel: () -> Void

    public init(onCancel: @escaping () -> Void) {
        self.onCancel = onCancel
    }

    public func cancel() {
        onCancel()
    }
}

public protocol SessionClient: AnyObject {
    var current: SessionInfo { get }

    func observe(_ onChange: @escaping (SessionInfo) -> Void) -> SessionObservation

    func login(username: String, password: String, rememberPassword: Bool) async -> LoginOutcome

    func logout() async
}
