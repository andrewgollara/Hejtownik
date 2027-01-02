import Foundation

public enum NotificationTarget: Equatable, Sendable {
    case post(slug: String)
    case profile(username: String)

    public static func of(_ item: NotificationItem) -> NotificationTarget? {
        if let slug = item.postSlug, !slug.isEmpty { return .post(slug: slug) }
        let key = [item.type, item.resourceName ?? "", item.resourceAction ?? ""].joined(separator: " ").lowercased()
        let aboutAPost = ["mention", "like", "reaction", "comment", "reply"].contains { key.contains($0) }
        if !aboutAPost, key.contains("follow"), let sender = item.senderName, !sender.isEmpty {
            return .profile(username: sender)
        }
        return nil
    }
}
