import Foundation

public enum CompactCount {
    public static func format(_ count: Int) -> String {
        let n = abs(count)
        let sign = count < 0 ? "-" : ""
        let body: String
        switch n {
        case ..<1_000: body = String(n)
        case ..<10_000: body = "\(oneDecimal(n, unit: 1_000)) tys."
        case ..<1_000_000: body = "\(n / 1_000) tys."
        case ..<10_000_000: body = "\(oneDecimal(n, unit: 1_000_000)) mln"
        default: body = "\(n / 1_000_000) mln"
        }
        return sign + body
    }

    private static func oneDecimal(_ n: Int, unit: Int) -> String {
        let whole = n / unit
        let tenth = (n % unit) * 10 / unit
        return tenth == 0 ? String(whole) : "\(whole),\(tenth)"
    }
}
