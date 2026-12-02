import Foundation

public enum HejtoLink: Equatable, Sendable {

    case mention(username: String)

    case tag(String)

    case post(slug: String)

    case external(String)
}

public enum HejtoLinkClassifier {
    private static let hejtoWeb = "https://www.hejto.pl"
    private static let hejtoOrigins = ["https://www.hejto.pl", "http://www.hejto.pl", "https://hejto.pl", "http://hejto.pl"]

    public static func classify(_ raw: String) -> HejtoLink {
        let absolute = toAbsolute(raw.trimmingCharacters(in: .whitespacesAndNewlines))
        guard let pathStart = hejtoPathStart(of: absolute) else { return .external(absolute) }
        var path = String(absolute[pathStart...])
        if let query = path.firstIndex(of: "?") { path = String(path[..<query]) }
        if let fragment = path.firstIndex(of: "#") { path = String(path[..<fragment]) }
        if let username = segment(after: "/uzytkownik/", in: path) { return .mention(username: decode(username)) }
        if let tag = segment(after: "/tag/", in: path) { return .tag(decode(tag)) }
        if let slug = segment(after: "/wpis/", in: path) {

            let decoded = decode(slug)
            if isPlainSlug(decoded) { return .post(slug: decoded) }
        }
        return .external(absolute)
    }

    private static func hejtoPathStart(of absolute: String) -> String.Index? {
        let lower = absolute.lowercased()
        for origin in hejtoOrigins where lower.hasPrefix(origin) {
            let rest = lower.dropFirst(origin.count)
            if rest.isEmpty || rest.hasPrefix("/") || rest.hasPrefix("?") || rest.hasPrefix("#") {
                return absolute.index(absolute.startIndex, offsetBy: origin.count)
            }
        }
        return nil
    }

    private static func segment(after prefix: String, in path: String) -> String? {
        guard path.hasPrefix(prefix) else { return nil }
        var rest = String(path.dropFirst(prefix.count))
        if rest.hasSuffix("/") { rest.removeLast() }
        guard !rest.isEmpty, !rest.contains("/") else { return nil }
        return rest
    }

    private static func isPlainSlug(_ slug: String) -> Bool {
        !slug.isEmpty && slug != "." && slug != ".." &&
            slug.allSatisfy { $0.isLetter || $0.isNumber || $0 == "-" || $0 == "_" || $0 == "." || $0 == "~" }
    }

    private static func toAbsolute(_ url: String) -> String {
        if url.hasPrefix("//") { return "https:" + url }
        if url.hasPrefix("/") { return hejtoWeb + url }
        if hasScheme(url) { return url }
        return hejtoWeb + "/" + url
    }

    private static func hasScheme(_ url: String) -> Bool {
        guard let first = url.first, first.isASCII, first.isLetter else { return false }
        for character in url.dropFirst() {
            if character == ":" { return true }
            guard character.isASCII, character.isLetter || character.isNumber || character == "+" || character == "." || character == "-" else {
                return false
            }
        }
        return false
    }

    private static func decode(_ segment: String) -> String {
        segment.removingPercentEncoding ?? segment
    }
}
