import Foundation

public enum Initials {
    public static func of(_ name: String) -> String {
        let parts = name.split(whereSeparator: { $0.isWhitespace || $0 == "_" || $0 == "." || $0 == "-" })
        switch parts.count {
        case 0: return "?"
        case 1: return String(parts[0].prefix(2)).uppercased()
        default: return (String(parts[0].prefix(1)) + String(parts[1].prefix(1))).uppercased()
        }
    }
}
