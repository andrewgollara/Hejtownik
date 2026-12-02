import Foundation
import Testing
@testable import HejtownikKit

@MainActor
struct PostDetailWriteTests {
    let other = AuthorInfo(username: "marek_k")

    func model(_ client: FakePostsClient, session: FakeSessionClient, post: PostSummary? = TestData.post("post-1")) -> PostDetailModel {
        PostDetailModel(slug: "post-1", post: post, posts: client, session: session, now: { TestData.now })
    }

    func comment(_ uuid: String, author: AuthorInfo? = nil, replies: [CommentNode] = []) -> CommentNode {
        CommentNode(uuid: uuid, content: "tekst \(uuid)", author: author ?? TestData.author, createdAt: TestData.now.addingTimeInterval(-600), replies: replies)
    }

    func settle(_ detail: PostDetailModel) async {
        for _ in 0..<400 where detail.sending { await Task.yield() }
        await detail.commentsTask?.value
    }

    @Test func aGuestIsSentToTheLoginAndNothingIsSent() {
        let client = FakePostsClient()
        let detail = model(client, session: FakeSessionClient(.loggedOut))
        detail.draft = "Cześć"
        var asked = 0
        detail.submit(onRequireLogin: { asked += 1 })
        detail.toggleFavorite(onRequireLogin: { asked += 1 })
        detail.toggleFollow(onRequireLogin: { asked += 1 })
        #expect(asked == 3)
        #expect(client.writeCalls.isEmpty)
    }

    @Test func aCommentIsSentThenTheCommentsReloadAndTheFieldClears() async {
        let client = FakePostsClient()
        client.commentPages[1] = .success(CommentPage(items: [comment("c1")], page: 1, hasNext: false, total: 1))
        let detail = model(client, session: FakeSessionClient(.loggedIn("kasia")))
        detail.draft = "  Nowy komentarz "
        detail.submit(onRequireLogin: {})
        await settle(detail)
        #expect(client.writeCalls == ["createComment Nowy komentarz parent=-"])
        #expect(detail.draft.isEmpty)
        #expect(client.commentRequests.count == 1, "the thread is read again after a write")
    }

    @Test func aReplyCarriesTheParentUuid() async {
        let client = FakePostsClient()
        let detail = model(client, session: FakeSessionClient(.loggedIn("kasia")))
        detail.startReply(to: comment("c7", author: other))
        detail.draft = "Odpowiedź"
        detail.submit(onRequireLogin: {})
        await settle(detail)
        #expect(client.writeCalls == ["createComment Odpowiedź parent=c7"])
        #expect(detail.replyTarget == nil)
    }

    @Test func aFailedSendKeepsTheDraftAndShowsTheError() async {
        let client = FakePostsClient()
        client.writeResult = .failure(.rateLimited)
        let detail = model(client, session: FakeSessionClient(.loggedIn("kasia")))
        detail.draft = "Treść"
        detail.submit(onRequireLogin: {})
        await settle(detail)
        #expect(detail.draft == "Treść")
        #expect(detail.actionError == .rateLimited)
        #expect(!detail.sending)
    }

    @Test func anEmptyDraftIsNotSent() {
        let client = FakePostsClient()
        let detail = model(client, session: FakeSessionClient(.loggedIn("kasia")))
        detail.draft = "   \n"
        #expect(!detail.canSend)
        detail.submit(onRequireLogin: {})
        #expect(client.writeCalls.isEmpty)
    }

    @Test func editingStartsFromTheStoredMarkdownAndSendsItBackWithTheParent() async {
        let client = FakePostsClient()
        client.editorStoredPrefix = "[edytuj] "
        let child = comment("c1-1")
        client.commentPages[1] = .success(CommentPage(items: [comment("c1", replies: [child])], page: 1, hasNext: false, total: 2))
        let detail = model(client, session: FakeSessionClient(.loggedIn("kasia")))
        detail.start()
        await detail.loadTask?.value
        detail.startEdit(of: child)
        #expect(detail.draft == "[edytuj] tekst c1-1")
        detail.draft = "[edytuj] poprawione"
        detail.submit(onRequireLogin: {})
        await settle(detail)
        #expect(client.writeCalls == ["editComment c1-1 poprawione parent=c1"])
    }

    @Test func onlyTheAuthorOwnsAPostOrAComment() {
        let detail = model(FakePostsClient(), session: FakeSessionClient(.loggedIn("Kasia")))
        #expect(detail.isOwnPost, "the comparison ignores case")
        #expect(detail.isOwn(AuthorInfo(username: "kasia")))
        #expect(!detail.isOwn(other))
        let guest = model(FakePostsClient(), session: FakeSessionClient(.loggedOut))
        #expect(!guest.isOwnPost)
    }

    @Test func favouriteAndFollowAreOptimisticAndRolledBackOnAFailure() async {
        let client = FakePostsClient()
        let detail = model(client, session: FakeSessionClient(.loggedIn("kasia")))
        detail.toggleFavorite(onRequireLogin: {})
        #expect(detail.post?.isFavorited == true)
        for _ in 0..<200 where client.writeCalls.isEmpty { await Task.yield() }
        #expect(client.writeCalls == ["favorite post-1 true"])

        client.writeResult = .failure(.server)
        for _ in 0..<200 { await Task.yield() }
        detail.toggleFollow(onRequireLogin: {})
        #expect(detail.post?.isFollowed == true)
        for _ in 0..<400 where detail.post?.isFollowed == true { await Task.yield() }
        #expect(detail.post?.isFollowed == false)
        #expect(detail.actionError == .server)
    }

    @Test func aCommentLikeIsOptimisticInsideTheTree() async {
        let client = FakePostsClient()
        let child = comment("c1-1")
        client.commentPages[1] = .success(CommentPage(items: [comment("c1", replies: [child])], page: 1, hasNext: false, total: 2))
        let detail = model(client, session: FakeSessionClient(.loggedIn("kasia")))
        detail.start()
        await detail.loadTask?.value
        detail.toggleCommentLike(child, onRequireLogin: {})
        let liked = detail.commentRows.first { $0.id == "c1-1" }?.node
        #expect(liked?.isLiked == true)
        #expect(liked?.numLikes == 1)
        for _ in 0..<200 where client.writeCalls.isEmpty { await Task.yield() }
        #expect(client.writeCalls == ["commentLike c1-1 true"])
    }

    @Test func deletingOwnPostClosesTheScreenAndDeletingACommentReloads() async {
        let client = FakePostsClient()
        let detail = model(client, session: FakeSessionClient(.loggedIn("kasia")))
        detail.deleteComment(comment("c9"))
        await settle(detail)
        #expect(client.writeCalls == ["deleteComment c9"])
        #expect(client.commentRequests.count == 1)
        detail.deletePost()
        await settle(detail)
        #expect(detail.postDeleted)
        #expect(client.writeCalls.last == "deletePost post-1")
    }

    @Test func aPostEditSavesTheEditedTextAndTitleOnlyForALink() async {
        let client = FakePostsClient()
        let own = PostSummary(slug: "post-1", title: "Tytuł", content: "Treść", author: TestData.author, createdAt: TestData.now)
        client.postResults["post-1"] = .success(own)
        let detail = model(client, session: FakeSessionClient(.loggedIn("kasia")), post: own)
        detail.startPostEdit()
        #expect(detail.postEditor?.text == "Treść")
        detail.postEditor?.text = "Nowa treść"
        detail.savePostEdit()
        await settle(detail)
        #expect(client.writeCalls == ["editPost post-1 Nowa treść title=-"])
        #expect(detail.postEditor == nil)
    }
}
