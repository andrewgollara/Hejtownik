import Foundation

public enum LinkAction: Equatable {
    case openPost(slug: String)
    case openProfile(username: String)
    case openTag(String)
    case openExternal(URL)
    case ignore
}

public enum LinkRouter {
    public static func action(for link: HejtoLink) -> LinkAction {
        switch link {
        case .post(let slug):
            return .openPost(slug: slug)
        case .external(let raw):
            guard let safe = SafeExternalURL.validate(raw), let url = URL(string: safe) else { return .ignore }
            return .openExternal(url)
        case .mention(let username):
            return .openProfile(username: username)
        case .tag(let name):
            return .openTag(name)
        }
    }
}
