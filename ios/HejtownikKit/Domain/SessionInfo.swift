import Foundation

public enum LoginFailure: Equatable, Sendable {
    case invalidCredentials, flowChanged, botProtection, rateLimited, network

    public var message: String {
        switch self {
        case .invalidCredentials: return "Nieprawidłowy login lub hasło."
        case .flowChanged: return "Logowanie jest chwilowo niedostępne."
        case .botProtection: return "Strona wymaga weryfikacji w przeglądarce."
        case .rateLimited: return "Za dużo prób. Spróbuj ponownie za chwilę."
        case .network: return "Brak połączenia z siecią."
        }
    }
}

public enum LoginOutcome: Equatable, Sendable {
    case success
    case failure(LoginFailure)
}

public struct SessionInfo: Equatable, Sendable {
    public enum Kind: Equatable, Sendable {
        case unknown, loggedOut, loggedIn
    }

    public var kind: Kind
    public var username: String?

    public var logoutReason: LoginFailure?

    public init(kind: Kind, username: String? = nil, logoutReason: LoginFailure? = nil) {
        self.kind = kind
        self.username = username
        self.logoutReason = logoutReason
    }

    public static let unknown = SessionInfo(kind: .unknown)
    public static let loggedOut = SessionInfo(kind: .loggedOut)

    public static func loggedIn(_ username: String) -> SessionInfo {
        SessionInfo(kind: .loggedIn, username: username)
    }

    public var isLoggedIn: Bool { kind == .loggedIn }
}
