import Foundation
import HejtownikKit
import HejtownikCore

extension SessionInfo {

    init(bridge: BridgeSession) {
        let kind: SessionInfo.Kind
        if bridge.kind == BridgeSessionKind.loggedIn {
            kind = .loggedIn
        } else if bridge.kind == BridgeSessionKind.loggedOut {
            kind = .loggedOut
        } else {
            kind = .unknown
        }
        self.init(kind: kind, username: bridge.username, logoutReason: LoginFailure(bridge: bridge.logoutReason))
    }
}

extension LoginFailure {
    init?(bridge: BridgeLoginFailure?) {
        guard let bridge else { return nil }
        if bridge == BridgeLoginFailure.invalidCredentials {
            self = .invalidCredentials
        } else if bridge == BridgeLoginFailure.flowChanged {
            self = .flowChanged
        } else if bridge == BridgeLoginFailure.botProtection {
            self = .botProtection
        } else if bridge == BridgeLoginFailure.rateLimited {
            self = .rateLimited
        } else {
            self = .network
        }
    }
}
