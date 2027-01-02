import Foundation

public final class SampleSocialClient: SocialClient {
    private let now: Date

    public init(now: Date = Date()) {
        self.now = now
    }

    public func notifications(page: Int) async -> Result<NotificationPage, AppError> {
        guard page <= 1 else { return .success(NotificationPage(items: [], page: page, hasNext: false)) }
        return .success(NotificationPage(items: [
            NotificationItem(uuid: "n1", type: "comment", excerpt: "Dobry wpis, dzięki!", senderName: "marek_k", createdAt: now.addingTimeInterval(-900), isRead: false),
            NotificationItem(uuid: "n2", type: "like", senderName: "ania", createdAt: now.addingTimeInterval(-7_200), isRead: true),
        ], page: 1, hasNext: false))
    }

    public func markAllNotificationsRead() async -> Result<Void, AppError> { .success(()) }

    public func profile(username: String) async -> Result<ProfileInfo, AppError> {
        .success(ProfileInfo(username: username, description: "Piszę w Kotlinie i Swifcie.", city: "Łódź", rank: "Weteran", numFollows: 12, numPosts: 34, numComments: 560, memberSince: now.addingTimeInterval(-86_400 * 400)))
    }

    public func setFollowUser(username: String, _ on: Bool) async -> Result<Void, AppError> { .success(()) }
    public func setBlockUser(username: String, _ on: Bool) async -> Result<Void, AppError> { .success(()) }

    public func searchUsers(query: String, page: Int) async -> Result<[ProfileInfo], AppError> {
        .success(page <= 1 ? [ProfileInfo(username: "marek_k", numPosts: 10)] : [])
    }

    public func users(query: String?, sortByName: Bool, page: Int) async -> Result<[ProfileInfo], AppError> {
        .success(page <= 1 ? [ProfileInfo(username: "marek_k", rank: "Weteran"), ProfileInfo(username: "ania", rank: "Nowicjusz")] : [])
    }

    public func searchPosts(query: String, page: Int) async -> Result<FeedPage, AppError> {
        .success(FeedPage(items: page <= 1 ? SampleData.posts(now: now) : [], page: page, hasNext: false))
    }

    public func tags(query: String?, page: Int) async -> Result<[TagInfo], AppError> {
        .success(page <= 1 ? [TagInfo(name: "kotlin", numPosts: 120, numFollows: 30), TagInfo(name: "swift", numPosts: 80, numFollows: 21)] : [])
    }

    public func setFollowTag(name: String, _ on: Bool) async -> Result<Void, AppError> { .success(()) }
}
