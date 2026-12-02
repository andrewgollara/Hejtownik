import Foundation

public enum SafeExternalURL {
    private static let openableSchemes: Set<String> = ["http", "https", "mailto"]

    public static func validate(_ raw: String) -> String? {
        let scalars = Array(raw.unicodeScalars)
        var start = 0
        var end = scalars.count
        while start < end, isTrimmable(scalars[start]) { start += 1 }
        while end > start, isTrimmable(scalars[end - 1]) { end -= 1 }
        let body = scalars[start..<end]
        guard !body.isEmpty, !body.contains(where: isForbiddenInside) else { return nil }
        var url = ""
        url.unicodeScalars.append(contentsOf: body)

        guard let colon = url.firstIndex(of: ":") else { return nil }
        let schemeText = String(url[..<colon])
        guard isSchemeSyntax(schemeText) else { return nil }
        let scheme = schemeText.lowercased()
        guard openableSchemes.contains(scheme) else { return nil }
        let rest = String(url[url.index(after: colon)...])
        let valid = scheme == "mailto" ? !rest.isEmpty : hasHost(rest)
        return valid ? scheme + ":" + rest : nil
    }

    private static func isTrimmable(_ scalar: Unicode.Scalar) -> Bool {
        scalar.properties.isWhitespace || scalar.properties.generalCategory == .control
    }

    private static func isForbiddenInside(_ scalar: Unicode.Scalar) -> Bool {
        isTrimmable(scalar) || scalar.properties.generalCategory == .format
    }

    private static func isSchemeSyntax(_ scheme: String) -> Bool {
        guard let first = scheme.first, first.isASCII, first.isLetter else { return false }
        return scheme.dropFirst().allSatisfy { $0.isASCII && ($0.isLetter || $0.isNumber || $0 == "+" || $0 == "." || $0 == "-") }
    }

    private static func hasHost(_ rest: String) -> Bool {
        guard rest.hasPrefix("//") else { return false }
        let authority = rest.dropFirst(2).prefix(while: { $0 != "/" && $0 != "?" && $0 != "#" })
        if authority.contains("@") || authority.contains("\\") { return false }
        let host: Substring
        if authority.hasPrefix("[") {
            host = authority.dropFirst().prefix(while: { $0 != "]" })
        } else {
            host = authority.prefix(while: { $0 != ":" })
        }
        return !host.isEmpty
    }
}
