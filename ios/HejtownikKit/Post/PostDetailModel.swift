import Foundation
import Observation

public enum PostDetailLoadState: Equatable, Sendable {
    case loading
    case content
    case error(AppError)
}

@Observable @MainActor
public final class PostDetailModel {
    public let slug: String
    public private(set) var post: PostSummary?
    public private(set) var loadState: PostDetailLoadState
    public private(set) var comments: [CommentNode] = []
    public private(set) var commentRows: [CommentRow] = []
    public private(set) var commentsTotal = 0
    public private(set) var commentsLoading = false
    public private(set) var commentsError: AppError?
    public private(set) var commentsEndReached = false
    public private(set) var ordering: CommentOrdering = .oldest
    public private(set) var collapsed: Set<String> = []
    public private(set) var revealed = false
    public var draft = ""
    public private(set) var replyTarget: CommentNode?
    public private(set) var editingComment: CommentNode?
    public private(set) var sending = false
    public private(set) var actionError: AppError?
    public var postEditor: PostEditorState?
    public private(set) var postDeleted = false
    public private(set) var commentImages: [PickedImage] = []
    public static let maxCommentImages = 3
    private var pollVoteInFlight = false

    private let posts: PostsClient
    private let session: SessionClient
    private let now: () -> Date
    private let calendar: Calendar
    private var nextCommentsPage = 1
    private var generation = 0
    private var likeInFlight = false
    private var favoriteInFlight = false
    private var followInFlight = false
    private(set) var loadTask: Task<Void, Never>?
    private(set) var commentsTask: Task<Void, Never>?
    private(set) var likeTask: Task<Void, Never>?

    public init(
        slug: String,
        post: PostSummary?,
        posts: PostsClient,
        session: SessionClient,
        now: @escaping () -> Date = { Date() },
        calendar: Calendar = .hejto
    ) {
        self.slug = slug
        self.post = post
        self.posts = posts
        self.session = session
        self.now = now
        self.calendar = calendar
        loadState = post == nil ? .loading : .content
    }

    public var timeLabel: String? {
        post.map { RelativeTime.label(createdAt: $0.createdAt, now: now(), calendar: calendar) }
    }

    public func timeLabel(for comment: CommentNode) -> String {
        RelativeTime.label(createdAt: comment.createdAt, now: now(), calendar: calendar)
    }

    public var isMasked: Bool {
        guard let post else { return false }
        return !revealed && PostCardMapper.maskReason(of: post) != nil
    }

    public var maskReason: String? {
        guard let post, isMasked else { return nil }
        return PostCardMapper.maskReason(of: post)?.label
    }

    public var commentsLabel: String { PolishPlural.comments(commentsTotal) }

    public func start() {
        guard loadTask == nil else { return }
        loadTask = Task { [weak self] in
            guard let self else { return }
            if self.post == nil {
                switch await self.posts.post(slug: self.slug) {
                case .success(let loaded):
                    self.post = loaded
                    self.loadState = .content
                case .failure(let error):
                    self.loadState = .error(error)
                    return
                }
            }
            await self.loadComments(reset: true)
        }
    }

    public func retry() {
        if case .error = loadState {
            loadTask = nil
            start()
        } else if commentsError != nil {
            commentsError = nil
            let fromScratch = comments.isEmpty
            commentsTask = Task { [weak self] in
                await self?.loadComments(reset: fromScratch)
            }
        }
    }

    public func loadMoreComments() {
        guard loadState == .content, !commentsLoading, !commentsEndReached, commentsError == nil else { return }
        commentsTask = Task { [weak self] in
            await self?.loadComments(reset: false)
        }
    }

    public func setOrdering(_ value: CommentOrdering) {
        guard value != ordering else { return }
        ordering = value
        commentsTask?.cancel()
        commentsTask = Task { [weak self] in
            await self?.loadComments(reset: true)
        }
    }

    private func loadComments(reset: Bool) async {
        if reset {
            generation += 1
            nextCommentsPage = 1
            comments = []
            commentRows = []
            commentsEndReached = false
            commentsError = nil
        }
        let requestGeneration = generation
        let page = nextCommentsPage
        commentsLoading = true
        let result = await posts.comments(slug: slug, page: page, ordering: ordering)
        guard requestGeneration == generation else { return }
        commentsLoading = false
        switch result {
        case .success(let commentPage):
            let known = Set(comments.map(\.uuid))
            comments.append(contentsOf: commentPage.items.filter { !known.contains($0.uuid) })
            commentsTotal = commentPage.total
            nextCommentsPage = page + 1
            commentsEndReached = !commentPage.hasNext || commentPage.items.isEmpty
            rebuildRows()
        case .failure(let error):
            commentsError = error
        }
    }

    public func toggleCollapsed(_ uuid: String) {
        if collapsed.contains(uuid) {
            collapsed.remove(uuid)
        } else {
            collapsed.insert(uuid)
        }
        rebuildRows()
    }

    private func rebuildRows() {
        commentRows = CommentTree.flatten(comments, collapsed: collapsed)
    }

    public func toggleLike(wantsLiked: Bool, onRequireLogin: () -> Void) {
        guard session.current.isLoggedIn else {
            onRequireLogin()
            return
        }
        guard var current = post, current.isLiked != wantsLiked, !likeInFlight else { return }
        likeInFlight = true
        let countBefore = current.numLikes
        current.isLiked = wantsLiked
        current.numLikes = max(0, countBefore + (wantsLiked ? 1 : -1))
        post = current
        likeTask = Task { [weak self] in
            guard let self else { return }
            let result: Result<Void, AppError>
            if wantsLiked {
                result = await self.posts.like(slug: self.slug)
            } else {
                result = await self.posts.unlike(slug: self.slug)
            }
            self.likeInFlight = false
            if case .failure(let error) = result, !(wantsLiked ? error == .conflict : error == .notFound), var rollback = self.post, rollback.isLiked == wantsLiked {
                rollback.isLiked = !wantsLiked
                rollback.numLikes = countBefore
                self.post = rollback
            }
        }
    }

    public func reveal() {
        revealed = true
    }

    public func toggleFavorite(onRequireLogin: () -> Void) {
        guard session.current.isLoggedIn else { onRequireLogin(); return }
        guard var current = post, !favoriteInFlight else { return }
        let wanted = !current.isFavorited
        favoriteInFlight = true
        current.isFavorited = wanted
        post = current
        Task { [weak self] in
            guard let self else { return }
            let result = await self.posts.setFavorite(slug: self.slug, wanted)
            self.favoriteInFlight = false
            if case .failure(let error) = result, !(wanted ? error == .conflict : error == .notFound), var rollback = self.post {
                rollback.isFavorited = !wanted
                self.post = rollback
                self.actionError = error
            }
        }
    }

    public func toggleFollow(onRequireLogin: () -> Void) {
        guard session.current.isLoggedIn else { onRequireLogin(); return }
        guard var current = post, !followInFlight else { return }
        let wanted = !current.isFollowed
        followInFlight = true
        current.isFollowed = wanted
        post = current
        Task { [weak self] in
            guard let self else { return }
            let result = await self.posts.setFollow(slug: self.slug, wanted)
            self.followInFlight = false
            if case .failure(let error) = result, !(wanted ? error == .conflict : error == .notFound), var rollback = self.post {
                rollback.isFollowed = !wanted
                self.post = rollback
                self.actionError = error
            }
        }
    }

    public var isLoggedIn: Bool { session.current.isLoggedIn }

    public func isOwn(_ author: AuthorInfo) -> Bool {
        guard let name = session.current.username else { return false }
        return session.current.isLoggedIn && name.caseInsensitiveCompare(author.username) == .orderedSame
    }

    public var isOwnPost: Bool {
        guard let post else { return false }
        return isOwn(post.author)
    }

    public var canComment: Bool { post?.commentsEnabled ?? false }

    public func startReply(to comment: CommentNode) {
        editingComment = nil
        replyTarget = comment
        draft = ""
        actionError = nil
    }

    public func startEdit(of comment: CommentNode) {
        replyTarget = nil
        editingComment = comment
        draft = posts.editableText(stored: comment.content.isEmpty ? comment.contentPlain : comment.content)
        actionError = nil
    }

    public func cancelCompose() {
        replyTarget = nil
        editingComment = nil
        commentImages = []
        draft = ""
        actionError = nil
    }

    public var canSend: Bool {
        !sending && !draft.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }

    public var canAttachImage: Bool {
        editingComment == nil && !sending && commentImages.count < PostDetailModel.maxCommentImages
    }

    public func addCommentImage(_ image: PickedImage) {
        guard canAttachImage else { return }
        commentImages.append(image)
    }

    public func removeCommentImage(at index: Int) {
        guard commentImages.indices.contains(index), !sending else { return }
        commentImages.remove(at: index)
    }

    func parentUUID(of uuid: String) -> String? {
        func search(_ nodes: [CommentNode], parent: String?) -> String?? {
            for node in nodes {
                if node.uuid == uuid { return .some(parent) }
                if let found = search(node.replies, parent: node.uuid) { return found }
            }
            return nil
        }
        return search(comments, parent: nil) ?? nil
    }

    public func submit(onRequireLogin: () -> Void) {
        guard session.current.isLoggedIn else { onRequireLogin(); return }
        guard canSend else { return }
        sending = true
        actionError = nil
        let text = draft.trimmingCharacters(in: .whitespacesAndNewlines)
        let reply = replyTarget
        let editing = editingComment
        let images = editing == nil ? commentImages : []
        Task { [weak self] in
            guard let self else { return }
            let result: Result<Void, AppError>
            var uploaded: [String] = []
            var uploadFailure: AppError?
            for image in images {
                switch await self.posts.uploadImage(image, forComment: true) {
                case .success(let uuid): uploaded.append(uuid)
                case .failure(let error): uploadFailure = error
                }
                if uploadFailure != nil { break }
            }
            if let uploadFailure {
                self.sending = false
                self.actionError = uploadFailure
                return
            }
            if let editing {
                let stored = editing.content.isEmpty ? editing.contentPlain : editing.content
                result = await self.posts.editComment(slug: self.slug, uuid: editing.uuid, content: self.posts.storedText(stored: stored, edited: text), parent: self.parentUUID(of: editing.uuid))
            } else {
                result = await self.posts.createComment(slug: self.slug, content: text, parent: reply?.uuid, imageUuids: uploaded)
            }
            self.sending = false
            switch result {
            case .success:
                self.replyTarget = nil
                self.editingComment = nil
                self.commentImages = []
                self.draft = ""
                self.reloadComments()
            case .failure(let error):
                self.actionError = error
            }
        }
    }

    public func votePoll(option: Int, onRequireLogin: () -> Void) {
        guard session.current.isLoggedIn else { onRequireLogin(); return }
        guard !pollVoteInFlight, let before = post?.poll, !before.hasVoted, !before.isClosed,
              before.options.contains(where: { $0.num == option }) else { return }
        pollVoteInFlight = true
        actionError = nil
        post?.poll = before.voted(option)
        Task { [weak self] in
            guard let self else { return }
            let result = await self.posts.votePoll(pollUuid: before.uuid, option: option)
            self.pollVoteInFlight = false
            if case .failure(let error) = result, error != .conflict {
                self.post?.poll = before
                self.actionError = error
            }
        }
    }

    public func deleteComment(_ comment: CommentNode) {
        guard session.current.isLoggedIn, !sending else { return }
        sending = true
        actionError = nil
        Task { [weak self] in
            guard let self else { return }
            let result = await self.posts.deleteComment(slug: self.slug, uuid: comment.uuid)
            self.sending = false
            switch result {
            case .success: self.reloadComments()
            case .failure(let error): self.actionError = error
            }
        }
    }

    public func toggleCommentLike(_ comment: CommentNode, onRequireLogin: () -> Void) {
        guard session.current.isLoggedIn else { onRequireLogin(); return }
        let wanted = !comment.isLiked
        let delta = wanted ? 1 : -1
        setCommentLike(uuid: comment.uuid, liked: wanted, delta: delta)
        Task { [weak self] in
            guard let self else { return }
            let result = await self.posts.setCommentLike(slug: self.slug, uuid: comment.uuid, wanted)
            if case .failure(let error) = result, !(wanted ? error == .conflict : error == .notFound) {
                self.setCommentLike(uuid: comment.uuid, liked: !wanted, delta: -delta)
                self.actionError = error
            }
        }
    }

    private func setCommentLike(uuid: String, liked: Bool, delta: Int) {
        func apply(_ nodes: [CommentNode]) -> [CommentNode] {
            nodes.map { node in
                var copy = node
                if copy.uuid == uuid {
                    copy.isLiked = liked
                    copy.numLikes = max(0, copy.numLikes + delta)
                }
                copy.replies = apply(copy.replies)
                return copy
            }
        }
        comments = apply(comments)
        rebuildRows()
    }

    private func reloadComments() {
        commentsTask?.cancel()
        commentsTask = Task { [weak self] in
            await self?.loadComments(reset: true)
        }
    }

    public func startPostEdit() {
        guard let post, isOwnPost else { return }
        let stored = post.content.isEmpty ? post.contentPlain : post.content
        postEditor = PostEditorState(title: post.title, text: posts.editableText(stored: stored), isLink: post.kind == .link)
    }

    public func savePostEdit() {
        guard let editor = postEditor, let post, !sending else { return }
        let text = editor.text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !text.isEmpty else { return }
        sending = true
        actionError = nil
        let stored = post.content.isEmpty ? post.contentPlain : post.content
        Task { [weak self] in
            guard let self else { return }
            let result = await self.posts.editPost(slug: self.slug, content: self.posts.storedText(stored: stored, edited: editor.text), title: editor.isLink ? editor.title : nil)
            self.sending = false
            switch result {
            case .success:
                self.postEditor = nil
                if case .success(let fresh) = await self.posts.post(slug: self.slug) { self.post = fresh }
            case .failure(let error):
                self.actionError = error
            }
        }
    }

    public func deletePost() {
        guard isOwnPost, !sending else { return }
        sending = true
        actionError = nil
        Task { [weak self] in
            guard let self else { return }
            let result = await self.posts.deletePost(slug: self.slug)
            self.sending = false
            switch result {
            case .success: self.postDeleted = true
            case .failure(let error): self.actionError = error
            }
        }
    }
}

public struct PostEditorState: Equatable, Sendable {
    public var title: String
    public var text: String
    public var isLink: Bool

    public init(title: String, text: String, isLink: Bool) {
        self.title = title
        self.text = text
        self.isLink = isLink
    }
}
