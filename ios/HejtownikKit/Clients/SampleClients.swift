import Foundation

public final class SampleSessionClient: SessionClient {
    public private(set) var current: SessionInfo
    public var loginOutcome: LoginOutcome
    private var observers: [UUID: (SessionInfo) -> Void] = [:]

    public init(initial: SessionInfo = .loggedOut, loginOutcome: LoginOutcome = .failure(.invalidCredentials)) {
        current = initial
        self.loginOutcome = loginOutcome
    }

    public func observe(_ onChange: @escaping (SessionInfo) -> Void) -> SessionObservation {
        let id = UUID()
        observers[id] = onChange
        onChange(current)
        return SessionObservation(onCancel: { [weak self] in self?.observers[id] = nil })
    }

    public func login(username: String, password: String, rememberPassword: Bool) async -> LoginOutcome {
        if case .success = loginOutcome { set(.loggedIn(username)) }
        return loginOutcome
    }

    public func logout() async {
        set(.loggedOut)
    }

    public func set(_ info: SessionInfo) {
        current = info
        for observer in observers.values { observer(info) }
    }
}

public final class SamplePostsClient: PostsClient {
    private let posts: [PostSummary]
    private let thread: [CommentNode]

    public init(now: Date = Date()) {
        posts = SampleData.posts(now: now)
        thread = SampleData.comments(now: now)
    }

    public func feed(_ request: FeedRequest) async -> Result<FeedPage, AppError> {
        guard request.page <= 1 else { return .success(FeedPage(items: [], page: request.page, hasNext: false)) }
        let items = request.tags.isEmpty ? posts : posts.filter { post in post.tags.contains(where: { request.tags.contains($0) }) }
        return .success(FeedPage(items: items, page: 1, hasNext: false))
    }

    public func post(slug: String) async -> Result<PostSummary, AppError> {
        if let found = posts.first(where: { $0.slug == slug }) { return .success(found) }
        return .failure(.notFound)
    }

    public func comments(slug: String, page: Int, ordering: CommentOrdering) async -> Result<CommentPage, AppError> {
        let items = page <= 1 ? thread : []
        return .success(CommentPage(items: items, page: page, hasNext: false, total: SampleData.count(thread)))
    }

    public func like(slug: String) async -> Result<Void, AppError> {
        .success(())
    }

    public func unlike(slug: String) async -> Result<Void, AppError> {
        .success(())
    }

    public func setFavorite(slug: String, _ on: Bool) async -> Result<Void, AppError> { .success(()) }
    public func setFollow(slug: String, _ on: Bool) async -> Result<Void, AppError> { .success(()) }
    public func setCommentLike(slug: String, uuid: String, _ liked: Bool) async -> Result<Void, AppError> { .success(()) }
    public func createComment(slug: String, content: String, parent: String?, imageUuids: [String]) async -> Result<Void, AppError> { .success(()) }
    public func editComment(slug: String, uuid: String, content: String, parent: String?) async -> Result<Void, AppError> { .success(()) }
    public func deleteComment(slug: String, uuid: String) async -> Result<Void, AppError> { .success(()) }
    public func deletePost(slug: String) async -> Result<Void, AppError> { .success(()) }
    public func editPost(slug: String, content: String, title: String?) async -> Result<Void, AppError> { .success(()) }
    public func createPost(_ draft: NewPostDraft) async -> Result<Void, AppError> { .success(()) }

    public func communities(query: String?, page: Int) async -> Result<[CommunityOption], AppError> {
        .success(page <= 1 ? [CommunityOption(slug: "ogolna", name: "Ogólna"), CommunityOption(slug: "kotlin", name: "Kotlin")] : [])
    }

    public func community(slug: String) async -> Result<CommunityInfo, AppError> {
        .success(CommunityInfo(slug: slug, name: "Ogólna", description: "Rozmowy o wszystkim.", numMembers: 1_200, numPosts: 340))
    }

    public func setCommunityMember(slug: String, _ on: Bool) async -> Result<Void, AppError> { .success(()) }
    public func votePoll(pollUuid: String, option: Int) async -> Result<Void, AppError> { .success(()) }
    public func uploadImage(_ image: PickedImage, forComment: Bool) async -> Result<String, AppError> { .success("sample-image") }

    public func editableText(stored: String) -> String { stored }
    public func storedText(stored: String, edited: String) -> String { edited }
}
