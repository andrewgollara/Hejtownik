import Foundation

public enum AppError: Error, Equatable, Sendable {
    case unauthorized, forbidden, notFound, conflict, locked, rateLimited, validation, server, network, loginFailed, decoding

    public var message: String {
        switch self {
        case .network: return "Brak połączenia z siecią. Sprawdź internet i spróbuj ponownie."
        case .rateLimited: return "Za dużo zapytań. Poczekaj chwilę i spróbuj ponownie."
        case .server: return "Serwer Hejto ma teraz problem. Spróbuj ponownie za chwilę."
        case .decoding: return "Nie udało się odczytać odpowiedzi serwera."
        case .unauthorized, .loginFailed: return "Sesja wygasła. Spróbuj ponownie."
        case .forbidden, .notFound, .conflict, .locked, .validation: return "Coś poszło nie tak. Spróbuj ponownie."
        }
    }
}
