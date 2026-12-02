import Foundation
import Observation

@Observable @MainActor
public final class LoginModel {
    public var username = ""
    public var password = ""

    public var rememberPassword = true
    public private(set) var isSubmitting = false
    private var failure: LoginFailure?
    private var logoutReason: LoginFailure?
    private let client: SessionClient

    public init(client: SessionClient, logoutReason: LoginFailure? = nil) {
        self.client = client
        self.logoutReason = logoutReason
    }

    public var canSubmit: Bool {
        !isSubmitting && !trimmedUsername.isEmpty && !password.isEmpty
    }

    public var message: LoginFailure? { failure ?? logoutReason }

    private var trimmedUsername: String { username.trimmingCharacters(in: .whitespacesAndNewlines) }

    public func submit() async {
        guard canSubmit else { return }
        isSubmitting = true
        failure = nil
        logoutReason = nil
        let outcome = await client.login(username: trimmedUsername, password: password, rememberPassword: rememberPassword)
        isSubmitting = false
        switch outcome {
        case .success:
            password = ""
        case .failure(let reason):
            failure = reason
        }
    }

    public func clearMessage() {
        failure = nil
        logoutReason = nil
    }
}
