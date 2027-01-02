import Foundation
import HejtownikKit
import HejtownikCore

extension NotificationItem {
    init(bridge item: BridgeNotification) {
        self.init(
            uuid: item.uuid,
            type: item.type,
            excerpt: item.excerpt,
            senderName: item.senderName,
            senderAvatarURLs: item.senderAvatarUrls,
            createdAt: Date(epochMillis: item.createdAtMillis),
            isRead: item.isRead,
            resourceName: item.resourceName,
            resourceAction: item.resourceAction,
            postSlug: item.postSlug
        )
    }
}

extension ProfileInfo {
    init(bridge profile: BridgeProfile) {
        self.init(
            username: profile.username,
            description: profile.about,
            city: profile.city,
            rank: profile.rank,
            rankColorHex: profile.rankColorHex,
            avatarURLs: profile.avatarUrls,
            backgroundURLs: profile.backgroundUrls,
            verified: profile.verified,
            sponsor: profile.sponsor,
            numFollows: Int(profile.numFollows),
            numPosts: Int(profile.numPosts),
            numComments: Int(profile.numComments),
            isFollowed: profile.isFollowed,
            isBlocked: profile.isBlocked,
            memberSince: profile.memberSinceMillis > 0 ? Date(epochMillis: profile.memberSinceMillis) : nil
        )
    }
}

final class CoreSocialClient: SocialClient {
    static let pageSize: Int32 = 20

    private func write(_ call: @escaping () async throws -> BridgeWriteResult) async -> Result<Void, AppError> {
        do {
            let result = try await call()
            return result.ok ? .success(()) : .failure(AppError(bridge: result.error))
        } catch {
            return .failure(.network)
        }
    }

    func notifications(page: Int) async -> Result<NotificationPage, AppError> {
        do {
            let result = try await HejtownikIos.shared.notifications(page: Int32(page), pageSize: CoreSocialClient.pageSize)
            if result.error == nil {
                return .success(NotificationPage(items: result.items.map { NotificationItem(bridge: $0) }, page: Int(result.page), hasNext: result.hasNext))
            }
            return .failure(AppError(bridge: result.error))
        } catch {
            return .failure(.network)
        }
    }

    func markAllNotificationsRead() async -> Result<Void, AppError> {
        await write { try await HejtownikIos.shared.markAllNotificationsRead() }
    }

    func profile(username: String) async -> Result<ProfileInfo, AppError> {
        do {
            let result = try await HejtownikIos.shared.profile(username: username)
            if let profile = result.profile {
                return .success(ProfileInfo(bridge: profile))
            }
            return .failure(AppError(bridge: result.error))
        } catch {
            return .failure(.network)
        }
    }

    func setFollowUser(username: String, _ on: Bool) async -> Result<Void, AppError> {
        await write { () async throws -> BridgeWriteResult in
            if on { return try await HejtownikIos.shared.followUser(username: username) }
            return try await HejtownikIos.shared.unfollowUser(username: username)
        }
    }

    func setBlockUser(username: String, _ on: Bool) async -> Result<Void, AppError> {
        await write { () async throws -> BridgeWriteResult in
            if on { return try await HejtownikIos.shared.blockUser(username: username) }
            return try await HejtownikIos.shared.unblockUser(username: username)
        }
    }

    func searchUsers(query: String, page: Int) async -> Result<[ProfileInfo], AppError> {
        do {
            let result = try await HejtownikIos.shared.searchUsers(query: query, page: Int32(page), pageSize: CoreSocialClient.pageSize)
            if result.error == nil {
                return .success(result.items.map { ProfileInfo(bridge: $0) })
            }
            return .failure(AppError(bridge: result.error))
        } catch {
            return .failure(.network)
        }
    }

    func users(query: String?, sortByName: Bool, page: Int) async -> Result<[ProfileInfo], AppError> {
        do {
            let result = try await HejtownikIos.shared.users(query: query, sortByName: sortByName, page: Int32(page), pageSize: CoreSocialClient.pageSize)
            if result.error == nil {
                return .success(result.items.map { ProfileInfo(bridge: $0) })
            }
            return .failure(AppError(bridge: result.error))
        } catch {
            return .failure(.network)
        }
    }

    func searchPosts(query: String, page: Int) async -> Result<FeedPage, AppError> {
        do {
            let result = try await HejtownikIos.shared.searchPosts(query: query, page: Int32(page))
            if let found = result.page {
                return .success(FeedPage(items: found.items.map { PostSummary(bridge: $0) }, page: Int(found.page), hasNext: found.hasNext))
            }
            return .failure(AppError(bridge: result.error))
        } catch {
            return .failure(.network)
        }
    }

    func tags(query: String?, page: Int) async -> Result<[TagInfo], AppError> {
        do {
            let result = try await HejtownikIos.shared.tags(query: query, page: Int32(page), pageSize: CoreSocialClient.pageSize)
            if result.error == nil {
                return .success(result.items.map { TagInfo(name: $0.name, numPosts: Int($0.numPosts), numFollows: Int($0.numFollows), isFollowed: $0.isFollowed, isBlocked: $0.isBlocked) })
            }
            return .failure(AppError(bridge: result.error))
        } catch {
            return .failure(.network)
        }
    }

    func setFollowTag(name: String, _ on: Bool) async -> Result<Void, AppError> {
        await write { () async throws -> BridgeWriteResult in
            if on { return try await HejtownikIos.shared.followTag(name: name) }
            return try await HejtownikIos.shared.unfollowTag(name: name)
        }
    }
}
