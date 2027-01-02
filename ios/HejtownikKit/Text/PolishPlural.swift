import Foundation

public enum PolishPluralForm: Equatable, Sendable {
    case one, few, many
}

public enum PolishPlural {
    public static func form(_ count: Int) -> PolishPluralForm {
        let n = abs(count)
        if n == 1 { return .one }
        let mod10 = n % 10
        let mod100 = n % 100
        if (2...4).contains(mod10) && !(12...14).contains(mod100) { return .few }
        return .many
    }

    public static func pick(_ count: Int, one: String, few: String, many: String) -> String {
        switch form(count) {
        case .one: return one
        case .few: return few
        case .many: return many
        }
    }

    public static func comments(_ count: Int) -> String {
        "\(count) \(pick(count, one: "komentarz", few: "komentarze", many: "komentarzy"))"
    }

    public static func likes(_ count: Int) -> String {
        "\(count) \(pick(count, one: "polubienie", few: "polubienia", many: "polubień"))"
    }

    public static func members(_ count: Int) -> String {
        "\(count) \(pick(count, one: "członek", few: "członków", many: "członków"))"
    }

    public static func posts(_ count: Int) -> String {
        "\(count) \(pick(count, one: "wpis", few: "wpisy", many: "wpisów"))"
    }

    public static func votes(_ count: Int) -> String {
        "\(count) \(pick(count, one: "głos", few: "głosy", many: "głosów"))"
    }

    public static func replies(_ count: Int) -> String {
        "\(count) \(pick(count, one: "odpowiedź", few: "odpowiedzi", many: "odpowiedzi"))"
    }
}
