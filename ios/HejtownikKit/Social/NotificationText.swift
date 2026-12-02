import Foundation

public enum NotificationText {
    public static func sentence(for item: NotificationItem) -> String {
        let who = item.senderName ?? "Ktoś"
        let key = [item.type, item.resourceName ?? "", item.resourceAction ?? ""].joined(separator: " ").lowercased()
        if key.contains("mention") { return "\(who) wspomniał(a) o Tobie" }
        if key.contains("comment") || key.contains("reply") { return "\(who) skomentował(a)" }
        if key.contains("like") { return "\(who) polubił(a) Twój wpis" }
        if key.contains("follow") { return "\(who) obserwuje Cię" }
        return "\(who): nowe powiadomienie"
    }
}
