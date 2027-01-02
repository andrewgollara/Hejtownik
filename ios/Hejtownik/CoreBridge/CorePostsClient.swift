import Foundation
import HejtownikKit
import HejtownikCore

final class CorePostsClient: PostsClient {
    static let commentsPageSize: Int32 = 20

    func feed(_ request: FeedRequest) async -> Result<FeedPage, AppError> {
        do {
            let result = try await HejtownikIos.shared.feed(
                sort: request.sorting.bridge,
                period: request.period.bridge,
                tags: request.tags,
                community: request.community,
                page: Int32(request.page),
                pageSize: Int32(request.pageSize)
            )
            if let page = result.page {
                return .success(FeedPage(items: page.items.map { PostSummary(bridge: $0) }, page: Int(page.page), hasNext: page.hasNext))
            }
            return .failure(AppError(bridge: result.error))
        } catch {
            return .failure(.network)
        }
    }

    func post(slug: String) async -> Result<PostSummary, AppError> {
        do {
            let result = try await HejtownikIos.shared.post(slug: slug)
            if let post = result.post {
                return .success(PostSummary(bridge: post))
            }
            return .failure(AppError(bridge: result.error))
        } catch {
            return .failure(.network)
        }
    }

    func comments(slug: String, page: Int, ordering: CommentOrdering) async -> Result<CommentPage, AppError> {
        do {
            let result = try await HejtownikIos.shared.comments(slug: slug, page: Int32(page), order: ordering.bridge, pageSize: CorePostsClient.commentsPageSize)
            if let commentPage = result.page {
                return .success(CommentPage(
                    items: commentPage.items.map { CommentNode(bridge: $0) },
                    page: Int(commentPage.page),
                    hasNext: commentPage.hasNext,
                    total: Int(commentPage.total)
                ))
            }
            return .failure(AppError(bridge: result.error))
        } catch {
            return .failure(.network)
        }
    }

    func like(slug: String) async -> Result<Void, AppError> {
        do {
            let result = try await HejtownikIos.shared.like(slug: slug)
            return result.ok ? .success(()) : .failure(AppError(bridge: result.error))
        } catch {
            return .failure(.network)
        }
    }

    func unlike(slug: String) async -> Result<Void, AppError> {
        do {
            let result = try await HejtownikIos.shared.unlike(slug: slug)
            return result.ok ? .success(()) : .failure(AppError(bridge: result.error))
        } catch {
            return .failure(.network)
        }
    }

    private func write(_ call: @escaping () async throws -> BridgeWriteResult) async -> Result<Void, AppError> {
        do {
            let result = try await call()
            return result.ok ? .success(()) : .failure(AppError(bridge: result.error))
        } catch {
            return .failure(.network)
        }
    }

    func setFavorite(slug: String, _ on: Bool) async -> Result<Void, AppError> {
        await write { () async throws -> BridgeWriteResult in
            if on { return try await HejtownikIos.shared.favorite(slug: slug) }
            return try await HejtownikIos.shared.unfavorite(slug: slug)
        }
    }

    func setFollow(slug: String, _ on: Bool) async -> Result<Void, AppError> {
        await write { () async throws -> BridgeWriteResult in
            if on { return try await HejtownikIos.shared.followPost(slug: slug) }
            return try await HejtownikIos.shared.unfollowPost(slug: slug)
        }
    }

    func setCommentLike(slug: String, uuid: String, _ liked: Bool) async -> Result<Void, AppError> {
        await write { () async throws -> BridgeWriteResult in
            if liked { return try await HejtownikIos.shared.likeComment(slug: slug, commentUuid: uuid) }
            return try await HejtownikIos.shared.unlikeComment(slug: slug, commentUuid: uuid)
        }
    }

    func createComment(slug: String, content: String, parent: String?, imageUuids: [String]) async -> Result<Void, AppError> {
        await write { try await HejtownikIos.shared.createComment(slug: slug, content: content, parentUuid: parent, imageUuids: imageUuids) }
    }

    func editComment(slug: String, uuid: String, content: String, parent: String?) async -> Result<Void, AppError> {
        await write { try await HejtownikIos.shared.editComment(slug: slug, commentUuid: uuid, content: content, parentUuid: parent) }
    }

    func deleteComment(slug: String, uuid: String) async -> Result<Void, AppError> {
        await write { try await HejtownikIos.shared.deleteComment(slug: slug, commentUuid: uuid) }
    }

    func deletePost(slug: String) async -> Result<Void, AppError> {
        await write { try await HejtownikIos.shared.deletePost(slug: slug) }
    }

    func editPost(slug: String, content: String, title: String?) async -> Result<Void, AppError> {
        await write { try await HejtownikIos.shared.editPost(slug: slug, content: content, title: title) }
    }

    func createPost(_ draft: NewPostDraft) async -> Result<Void, AppError> {
        await write {
            try await HejtownikIos.shared.createPost(community: draft.community, title: draft.title, link: draft.link, content: draft.content, nsfw: draft.nsfw, imageUuids: draft.imageUuids)
        }
    }

    func communities(query: String?, page: Int) async -> Result<[CommunityOption], AppError> {
        do {
            let result = try await HejtownikIos.shared.communities(query: query, page: Int32(page), pageSize: 20)
            if result.error == nil {
                return .success(result.items.map { CommunityOption(slug: $0.slug, name: $0.name) })
            }
            return .failure(AppError(bridge: result.error))
        } catch {
            return .failure(.network)
        }
    }

    func community(slug: String) async -> Result<CommunityInfo, AppError> {
        do {
            let result = try await HejtownikIos.shared.community(slug: slug)
            if let info = result.community {
                return .success(CommunityInfo(
                    slug: info.slug,
                    name: info.name,
                    description: info.about,
                    numMembers: Int(info.numMembers),
                    numPosts: Int(info.numPosts),
                    isMember: info.isMember,
                    avatarURLs: info.avatarUrls
                ))
            }
            return .failure(AppError(bridge: result.error))
        } catch {
            return .failure(.network)
        }
    }

    func setCommunityMember(slug: String, _ on: Bool) async -> Result<Void, AppError> {
        await write { () async throws -> BridgeWriteResult in
            if on { return try await HejtownikIos.shared.joinCommunity(slug: slug) }
            return try await HejtownikIos.shared.leaveCommunity(slug: slug)
        }
    }

    func votePoll(pollUuid: String, option: Int) async -> Result<Void, AppError> {
        await write { try await HejtownikIos.shared.votePoll(pollUuid: pollUuid, option: Int32(option)) }
    }

    func uploadImage(_ image: PickedImage, forComment: Bool) async -> Result<String, AppError> {
        do {
            let result = try await HejtownikIos.shared.uploadImage(base64: image.data.base64EncodedString(), filename: image.filename, mime: image.mime, forComment: forComment)
            if let uuid = result.uuid {
                return .success(uuid)
            }
            return .failure(AppError(bridge: result.error))
        } catch {
            return .failure(.network)
        }
    }

    func editableText(stored: String) -> String {
        HejtownikIos.shared.editableText(stored: stored)
    }

    func storedText(stored: String, edited: String) -> String {
        HejtownikIos.shared.storedText(stored: stored, edited: edited)
    }
}
