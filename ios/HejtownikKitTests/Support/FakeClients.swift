import Foundation
@testable import HejtownikKit

final class FakeSessionClient: SessionClient {
    private(set) var current: SessionInfo
    var loginOutcome: LoginOutcome = .success
    var loginCalls: [(username: String, password: String, remember: Bool)] = []
    var logoutCalls = 0
    var loginGate: Gate?
    private var observers: [UUID: (SessionInfo) -> Void] = [:]

    init(_ initial: SessionInfo = .loggedOut) {
        current = initial
    }

    func observe(_ onChange: @escaping (SessionInfo) -> Void) -> SessionObservation {
        let id = UUID()
        observers[id] = onChange
        onChange(current)
        return SessionObservation(onCancel: { [weak self] in self?.observers[id] = nil })
    }

    func login(username: String, password: String, rememberPassword: Bool) async -> LoginOutcome {
        loginCalls.append((username: username, password: password, remember: rememberPassword))
        if let gate = loginGate { await gate.wait() }
        if case .success = loginOutcome { push(.loggedIn(username)) }
        return loginOutcome
    }

    func logout() async {
        logoutCalls += 1
        push(.loggedOut)
    }

    func push(_ info: SessionInfo) {
        current = info
        for observer in observers.values { observer(info) }
    }

    var observerCount: Int { observers.count }
}

actor Gate {
    private var isOpen = false
    private var waiters: [CheckedContinuation<Void, Never>] = []

    func wait() async {
        if isOpen { return }
        await withCheckedContinuation { continuation in
            waiters.append(continuation)
        }
    }

    func open() {
        isOpen = true
        let resumed = waiters
        waiters = []
        for continuation in resumed { continuation.resume() }
    }

    var waiting: Int { waiters.count }
}

final class FakePostsClient: PostsClient {
    var feedPages: [Int: Result<FeedPage, AppError>] = [:]
    var feedRequests: [FeedRequest] = []
    var feedGate: Gate?
    var feedResponder: ((FeedRequest) -> Result<FeedPage, AppError>)?

    var postResults: [String: Result<PostSummary, AppError>] = [:]
    var commentPages: [Int: Result<CommentPage, AppError>] = [:]
    var commentRequests: [(page: Int, ordering: CommentOrdering)] = []
    var commentsGate: Gate?
    var commentsResponder: ((Int, CommentOrdering) -> Result<CommentPage, AppError>)?

    var likeResult: Result<Void, AppError> = .success(())
    var unlikeResult: Result<Void, AppError> = .success(())
    var likeCalls: [String] = []
    var unlikeCalls: [String] = []
    var likeGate: Gate?

    func feed(_ request: FeedRequest) async -> Result<FeedPage, AppError> {
        feedRequests.append(request)
        if let gate = feedGate { await gate.wait() }
        if let responder = feedResponder { return responder(request) }
        return feedPages[request.page] ?? .success(FeedPage(items: [], page: request.page, hasNext: false))
    }

    func post(slug: String) async -> Result<PostSummary, AppError> {
        postResults[slug] ?? .failure(.notFound)
    }

    func comments(slug: String, page: Int, ordering: CommentOrdering) async -> Result<CommentPage, AppError> {
        commentRequests.append((page: page, ordering: ordering))
        if let gate = commentsGate { await gate.wait() }
        if let responder = commentsResponder { return responder(page, ordering) }
        return commentPages[page] ?? .success(CommentPage(items: [], page: page, hasNext: false, total: 0))
    }

    func like(slug: String) async -> Result<Void, AppError> {
        likeCalls.append(slug)
        if let gate = likeGate { await gate.wait() }
        return likeResult
    }

    func unlike(slug: String) async -> Result<Void, AppError> {
        unlikeCalls.append(slug)
        if let gate = likeGate { await gate.wait() }
        return unlikeResult
    }

    var writeResult: Result<Void, AppError> = .success(())
    var writeCalls: [String] = []
    var writeGate: Gate?
    var communityResult: Result<[CommunityOption], AppError> = .success([CommunityOption(slug: "ogolna", name: "Ogólna")])
    var editorStoredPrefix = ""

    private func write(_ call: String) async -> Result<Void, AppError> {
        writeCalls.append(call)
        if let gate = writeGate { await gate.wait() }
        return writeResult
    }

    func setFavorite(slug: String, _ on: Bool) async -> Result<Void, AppError> { await write("favorite \(slug) \(on)") }
    func setFollow(slug: String, _ on: Bool) async -> Result<Void, AppError> { await write("follow \(slug) \(on)") }
    func setCommentLike(slug: String, uuid: String, _ liked: Bool) async -> Result<Void, AppError> { await write("commentLike \(uuid) \(liked)") }
    func createComment(slug: String, content: String, parent: String?, imageUuids: [String]) async -> Result<Void, AppError> {
        await write("createComment \(content) parent=\(parent ?? "-")" + (imageUuids.isEmpty ? "" : " images=\(imageUuids.joined(separator: ","))"))
    }
    func editComment(slug: String, uuid: String, content: String, parent: String?) async -> Result<Void, AppError> { await write("editComment \(uuid) \(content) parent=\(parent ?? "-")") }
    func deleteComment(slug: String, uuid: String) async -> Result<Void, AppError> { await write("deleteComment \(uuid)") }
    func deletePost(slug: String) async -> Result<Void, AppError> { await write("deletePost \(slug)") }
    func editPost(slug: String, content: String, title: String?) async -> Result<Void, AppError> { await write("editPost \(slug) \(content) title=\(title ?? "-")") }
    func createPost(_ draft: NewPostDraft) async -> Result<Void, AppError> {
        await write("createPost \(draft.community) title=\(draft.title ?? "-") link=\(draft.link ?? "-") nsfw=\(draft.nsfw) \(draft.content)" + (draft.imageUuids.isEmpty ? "" : " images=\(draft.imageUuids.joined(separator: ","))"))
    }
    var communityInfoResult: Result<CommunityInfo, AppError> = .success(CommunityInfo(slug: "ogolna", name: "Ogólna"))
    var uploadResults: [Result<String, AppError>] = []
    var uploadedImages: [(image: PickedImage, forComment: Bool)] = []
    func community(slug: String) async -> Result<CommunityInfo, AppError> { communityInfoResult }
    func setCommunityMember(slug: String, _ on: Bool) async -> Result<Void, AppError> { await write("member \(slug) \(on)") }
    func votePoll(pollUuid: String, option: Int) async -> Result<Void, AppError> { await write("vote \(pollUuid) \(option)") }
    func uploadImage(_ image: PickedImage, forComment: Bool) async -> Result<String, AppError> {
        uploadedImages.append((image: image, forComment: forComment))
        if uploadResults.isEmpty { return .success("img\(uploadedImages.count)") }
        return uploadResults.removeFirst()
    }
    func communities(query: String?, page: Int) async -> Result<[CommunityOption], AppError> { communityResult }
    func editableText(stored: String) -> String { editorStoredPrefix + stored }
    func storedText(stored: String, edited: String) -> String { edited.hasPrefix(editorStoredPrefix) ? String(edited.dropFirst(editorStoredPrefix.count)) : edited }
}

final class FakeSocialClient: SocialClient {
    var notificationPages: [Int: Result<NotificationPage, AppError>] = [:]
    var notificationRequests: [Int] = []
    var profileResults: [String: Result<ProfileInfo, AppError>] = [:]
    var userSearchResults: [String: Result<[ProfileInfo], AppError>] = [:]
    var postSearchResults: [String: Result<FeedPage, AppError>] = [:]
    var tagResults: Result<[TagInfo], AppError> = .success([])
    var searches: [String] = []
    var directoryResults: [Int: Result<[ProfileInfo], AppError>] = [:]
    var directoryRequests: [String] = []
    var writeResult: Result<Void, AppError> = .success(())
    var writeCalls: [String] = []

    func notifications(page: Int) async -> Result<NotificationPage, AppError> {
        notificationRequests.append(page)
        return notificationPages[page] ?? .success(NotificationPage(items: [], page: page, hasNext: false))
    }

    func markAllNotificationsRead() async -> Result<Void, AppError> {
        writeCalls.append("markAllRead")
        return writeResult
    }

    func profile(username: String) async -> Result<ProfileInfo, AppError> {
        profileResults[username] ?? .failure(.notFound)
    }

    func setFollowUser(username: String, _ on: Bool) async -> Result<Void, AppError> {
        writeCalls.append("followUser \(username) \(on)")
        return writeResult
    }

    func setBlockUser(username: String, _ on: Bool) async -> Result<Void, AppError> {
        writeCalls.append("blockUser \(username) \(on)")
        return writeResult
    }

    func searchUsers(query: String, page: Int) async -> Result<[ProfileInfo], AppError> {
        searches.append("users \(query) \(page)")
        return userSearchResults[query] ?? .success([])
    }

    func users(query: String?, sortByName: Bool, page: Int) async -> Result<[ProfileInfo], AppError> {
        directoryRequests.append("\(query ?? "-") \(sortByName) \(page)")
        return directoryResults[page] ?? .success([])
    }

    func searchPosts(query: String, page: Int) async -> Result<FeedPage, AppError> {
        searches.append("posts \(query) \(page)")
        return postSearchResults[query] ?? .success(FeedPage(items: [], page: page, hasNext: false))
    }

    func tags(query: String?, page: Int) async -> Result<[TagInfo], AppError> {
        searches.append("tags \(query ?? "-") \(page)")
        return tagResults
    }

    func setFollowTag(name: String, _ on: Bool) async -> Result<Void, AppError> {
        writeCalls.append("followTag \(name) \(on)")
        return writeResult
    }
}

enum TestData {
    static let now = Date(timeIntervalSince1970: 1_791_108_000)
    static let author = AuthorInfo(username: "kasia")

    static func post(_ slug: String, title: String = "Tytuł", excerpt: String = "Treść", numLikes: Int = 0, isLiked: Bool = false, nsfw: Bool = false, tags: [String] = []) -> PostSummary {
        PostSummary(slug: slug, title: title, excerpt: excerpt, author: author, tags: tags, nsfw: nsfw, numLikes: numLikes, isLiked: isLiked, createdAt: now.addingTimeInterval(-7_200))
    }

    static func page(_ slugs: [String], page: Int = 1, hasNext: Bool = true) -> Result<FeedPage, AppError> {
        .success(FeedPage(items: slugs.map { post($0) }, page: page, hasNext: hasNext))
    }
}
