import Foundation
import Observation

@Observable @MainActor
public final class ComposeModel {
    public enum Kind: Equatable, Sendable { case discussion, link }
    public enum Phase: Equatable, Sendable { case editing, sending, sent, failed(AppError) }

    public var kind: Kind = .discussion
    public var title = ""
    public var link = ""
    public var content = ""
    public var nsfw = false
    public var community: CommunityOption?
    public var communityQuery = ""
    public private(set) var communities: [CommunityOption] = []
    public private(set) var communitiesError: AppError?
    public private(set) var phase: Phase = .editing

    private let posts: PostsClient
    private let session: SessionClient
    private var communitiesTask: Task<Void, Never>?
    private var sendTask: Task<Void, Never>?

    public init(posts: PostsClient, session: SessionClient) {
        self.posts = posts
        self.session = session
    }

    public var isLoggedIn: Bool { session.current.isLoggedIn }

    public var missing: String? {
        if community == nil { return "Wybierz społeczność." }
        if content.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { return "Napisz treść wpisu." }
        if kind == .link {
            if title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { return "Podaj tytuł znaleziska." }
            if ComposeModel.validLink(link) == nil { return "Podaj adres zaczynający się od https://." }
        }
        return nil
    }

    public var canSend: Bool { missing == nil && phase != .sending && phase != .sent }

    public static func validLink(_ raw: String) -> String? {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let url = URL(string: trimmed), url.scheme?.lowercased() == "https", let host = url.host, !host.isEmpty,
              url.user == nil, url.password == nil else { return nil }
        return trimmed
    }

    public func loadCommunities() {
        communitiesTask?.cancel()
        let query = communityQuery.trimmingCharacters(in: .whitespacesAndNewlines)
        communitiesTask = Task { [weak self] in
            guard let self else { return }
            let result = await self.posts.communities(query: query.isEmpty ? nil : query, page: 1)
            if Task.isCancelled { return }
            switch result {
            case .success(let items):
                self.communities = items
                self.communitiesError = nil
            case .failure(let error):
                self.communitiesError = error
            }
        }
    }

    public func send() {
        guard canSend, let community else { return }
        guard session.current.isLoggedIn else {
            phase = .failed(.unauthorized)
            return
        }
        phase = .sending
        let draft: NewPostDraft
        if kind == .link, let address = ComposeModel.validLink(link) {
            draft = NewPostDraft(community: community.slug, title: title.trimmingCharacters(in: .whitespacesAndNewlines), link: address, content: content, nsfw: nsfw)
        } else {
            draft = NewPostDraft(community: community.slug, content: content, nsfw: nsfw)
        }
        sendTask = Task { [weak self] in
            guard let self else { return }
            let result = await self.posts.createPost(draft)
            switch result {
            case .success: self.phase = .sent
            case .failure(let error): self.phase = .failed(error)
            }
        }
    }

    public func dismissFailure() {
        if case .failed = phase { phase = .editing }
    }
}
