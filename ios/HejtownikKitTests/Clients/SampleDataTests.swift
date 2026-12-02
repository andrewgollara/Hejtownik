import Testing
@testable import HejtownikKit

struct SampleDataTests {
    @Test func everyPostKindAndOneMaskedPostAreThere() {
        let posts = SampleData.posts()
        #expect(Set(posts.map(\.slug)).count == posts.count, "slugs are unique")
        #expect(posts.contains { $0.kind == .article })
        #expect(posts.contains { $0.kind == .link })
        #expect(posts.contains { $0.kind == .offer })
        #expect(posts.contains { $0.nsfw })
    }

    @Test func theCommentThreadIsNestedAndCountedLikeTheApi() {
        let thread = SampleData.comments()
        #expect(thread.count == 2)
        #expect(thread[0].replies.count == 1)
        #expect(thread[0].replies[0].replies.count == 1)
        #expect(SampleData.count(thread) == 4)
    }

    @Test func theSampleClientsAnswer() async {
        let posts = SamplePostsClient()
        let page = await posts.feed(FeedRequest())
        #expect((try? page.get().items.count) == 5)
        let filtered = await posts.feed(FeedRequest(tags: ["kotlin"]))
        #expect((try? filtered.get().items.map(\.slug)) == [SampleData.discussionSlug])
        let empty = await posts.feed(FeedRequest(page: 2))
        #expect((try? empty.get().items.isEmpty) == true)
        let missing = await posts.post(slug: "nope")
        #expect((try? missing.get()) == nil)
    }
}
