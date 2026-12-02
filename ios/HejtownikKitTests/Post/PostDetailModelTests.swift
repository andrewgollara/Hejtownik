import Foundation
import Testing
@testable import HejtownikKit

@MainActor
struct PostDetailModelTests {
    let warsaw: Calendar = {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: "Europe/Warsaw")!
        return calendar
    }()

    func model(_ client: FakePostsClient, slug: String = "post-1", post: PostSummary? = TestData.post("post-1", numLikes: 5), session: FakeSessionClient = FakeSessionClient(.loggedOut)) -> PostDetailModel {
        PostDetailModel(slug: slug, post: post, posts: client, session: session, now: { TestData.now }, calendar: warsaw)
    }

    func comment(_ uuid: String, replies: [CommentNode] = []) -> CommentNode {
        CommentNode(uuid: uuid, content: uuid, author: TestData.author, createdAt: TestData.now.addingTimeInterval(-600), replies: replies)
    }

    func page(_ uuids: [String], page: Int = 1, hasNext: Bool = false, total: Int? = nil) -> Result<CommentPage, AppError> {
        .success(CommentPage(items: uuids.map { comment($0) }, page: page, hasNext: hasNext, total: total ?? uuids.count))
    }

    @Test func aPostHandedOverShowsAtOnceAndItsCommentsFollow() async {
        let client = FakePostsClient()
        client.commentPages[1] = .success(CommentPage(items: SampleData.comments(now: TestData.now), page: 1, hasNext: false, total: 4))
        let detail = model(client)
        #expect(detail.loadState == .content)
        #expect(detail.post?.slug == "post-1")
        #expect(detail.timeLabel == "2 godz. temu")
        detail.start()
        await detail.loadTask?.value
        #expect(client.commentRequests.map(\.page) == [1])
        #expect(client.commentRequests[0].ordering == .oldest)
        #expect(detail.commentRows.map(\.id) == ["c1", "c1-1", "c1-1-1", "c2"])
        #expect(detail.commentsTotal == 4)
        #expect(detail.commentsLabel == "4 komentarze")
        #expect(detail.commentsEndReached)
        #expect(detail.timeLabel(for: detail.commentRows[0].node) == "1 godz. temu")
    }

    @Test func aPostIsLoadedBySlugWhenTheFeedDidNotHaveIt() async {
        let client = FakePostsClient()
        client.postResults["post-1"] = .success(TestData.post("post-1", title: "Z serwera"))
        client.commentPages[1] = page(["c1"])
        let detail = model(client, post: nil)
        #expect(detail.loadState == .loading)
        detail.start()
        await detail.loadTask?.value
        #expect(detail.loadState == .content)
        #expect(detail.post?.title == "Z serwera")
        #expect(detail.commentRows.map(\.id) == ["c1"])
    }

    @Test func aMissingPostIsAnErrorAndAsksForNoComments() async {
        let client = FakePostsClient()
        let detail = model(client, post: nil)
        detail.start()
        await detail.loadTask?.value
        #expect(detail.loadState == .error(.notFound))
        #expect(client.commentRequests.isEmpty)
        client.postResults["post-1"] = .success(TestData.post("post-1"))
        detail.retry()
        await detail.loadTask?.value
        #expect(detail.loadState == .content)
    }

    @Test func commentPagesAppendDedupeAndStopOnAnEmptyPage() async {
        let client = FakePostsClient()
        client.commentPages[1] = page(["c1", "c2"], hasNext: true, total: 12)
        client.commentPages[2] = page(["c2", "c3"], page: 2, hasNext: true, total: 12)
        client.commentPages[3] = page([], page: 3, hasNext: true, total: 12)
        let detail = model(client)
        detail.start()
        await detail.loadTask?.value
        #expect(detail.commentRows.map(\.id) == ["c1", "c2"])
        #expect(!detail.commentsEndReached)
        detail.loadMoreComments()
        await detail.commentsTask?.value
        #expect(detail.commentRows.map(\.id) == ["c1", "c2", "c3"])
        detail.loadMoreComments()
        await detail.commentsTask?.value
        #expect(detail.commentsEndReached, "total counts replies, so a later page can be empty")
        detail.loadMoreComments()
        #expect(client.commentRequests.map(\.page) == [1, 2, 3])
    }

    @Test func changingTheOrderingReloadsAndDropsTheOldAnswer() async {
        let client = FakePostsClient()
        let gate = Gate()
        client.commentsGate = gate
        client.commentsResponder = { _, ordering in
            ordering == .newest ? self.page(["new"]) : self.page(["old"])
        }
        let detail = model(client)
        detail.start()
        let stale = detail.loadTask

        for _ in 0..<200 where client.commentRequests.isEmpty { await Task.yield() }
        detail.setOrdering(.newest)
        await gate.open()
        await stale?.value
        await detail.commentsTask?.value
        #expect(detail.commentRows.map(\.id) == ["new"])
        #expect(detail.ordering == .newest)
        #expect(client.commentRequests.map(\.ordering) == [.oldest, .newest])
    }

    @Test func aFailedCommentsPageCanBeRetried() async {
        let client = FakePostsClient()
        client.commentPages[1] = .failure(.server)
        let detail = model(client)
        detail.start()
        await detail.loadTask?.value
        #expect(detail.commentsError == .server)
        #expect(detail.loadState == .content, "the post is readable without its comments")
        client.commentPages[1] = page(["c1"])
        detail.retry()
        await detail.commentsTask?.value
        #expect(detail.commentsError == nil)
        #expect(detail.commentRows.map(\.id) == ["c1"])
    }

    @Test func collapsingAThreadHidesItsReplies() async {
        let client = FakePostsClient()
        client.commentPages[1] = .success(CommentPage(items: SampleData.comments(now: TestData.now), page: 1, hasNext: false, total: 4))
        let detail = model(client)
        detail.start()
        await detail.loadTask?.value
        detail.toggleCollapsed("c1")
        #expect(detail.commentRows.map(\.id) == ["c1", "c2"])
        #expect(detail.commentRows[0].isCollapsed)
        detail.toggleCollapsed("c1")
        #expect(detail.commentRows.count == 4)
    }

    @Test func likingThePostIsOptimisticAndGuestsAreSentToTheLogin() async {
        let client = FakePostsClient()
        let guest = model(client)
        var asked = false
        guest.toggleLike(wantsLiked: true, onRequireLogin: { asked = true })
        #expect(asked)
        #expect(client.likeCalls.isEmpty)

        let detail = model(client, session: FakeSessionClient(.loggedIn("kasia")))
        client.likeResult = .failure(.server)
        detail.toggleLike(wantsLiked: true, onRequireLogin: {})
        #expect(detail.post?.isLiked == true)
        #expect(detail.post?.numLikes == 6)
        await detail.likeTask?.value
        #expect(detail.post?.isLiked == false, "put back")
        #expect(detail.post?.numLikes == 5)
        client.likeResult = .success(())
        detail.toggleLike(wantsLiked: true, onRequireLogin: {})
        await detail.likeTask?.value
        #expect(detail.post?.isLiked == true)
        #expect(client.likeCalls == ["post-1", "post-1"])
    }

    @Test func aMaskedPostStaysMaskedUntilRevealed() {
        let detail = model(FakePostsClient(), post: TestData.post("post-1", nsfw: true))
        #expect(detail.isMasked)
        #expect(detail.maskReason == "Treści 18+")
        detail.reveal()
        #expect(!detail.isMasked)
        #expect(detail.maskReason == nil)
    }
}
