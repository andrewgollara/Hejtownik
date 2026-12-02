import Foundation
import HejtownikKit
import HejtownikCore

final class CoreSessionClient: SessionClient {
    var current: SessionInfo {
        SessionInfo(bridge: HejtownikIos.shared.currentSession())
    }

    func observe(_ onChange: @escaping (SessionInfo) -> Void) -> SessionObservation {
        let subscription = HejtownikIos.shared.observeSession { session in
            onChange(SessionInfo(bridge: session))
        }
        return SessionObservation(onCancel: { subscription.cancel() })
    }

    func login(username: String, password: String, rememberPassword: Bool) async -> LoginOutcome {
        do {
            let result = try await HejtownikIos.shared.login(username: username, password: password, rememberPassword: rememberPassword)
            if result.ok { return .success }
            return .failure(LoginFailure(bridge: result.failure) ?? .network)
        } catch {

            return .failure(.network)
        }
    }

    func logout() async {
        try? await HejtownikIos.shared.logout()
    }
}
