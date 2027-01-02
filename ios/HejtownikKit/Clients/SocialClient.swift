import Foundation

public protocol SocialClient: AnyObject {
    func notifications(page: Int) async -> Result<NotificationPage, AppError>
    func markAllNotificationsRead() async -> Result<Void, AppError>
    func profile(username: String) async -> Result<ProfileInfo, AppError>
    func setFollowUser(username: String, _ on: Bool) async -> Result<Void, AppError>
    func setBlockUser(username: String, _ on: Bool) async -> Result<Void, AppError>
    func searchUsers(query: String, page: Int) async -> Result<[ProfileInfo], AppError>
    func users(query: String?, sortByName: Bool, page: Int) async -> Result<[ProfileInfo], AppError>
    func searchPosts(query: String, page: Int) async -> Result<FeedPage, AppError>
    func tags(query: String?, page: Int) async -> Result<[TagInfo], AppError>
    func setFollowTag(name: String, _ on: Bool) async -> Result<Void, AppError>
}
