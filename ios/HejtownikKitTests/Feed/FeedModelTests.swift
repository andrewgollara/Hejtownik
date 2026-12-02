import Foundation
import Testing
@testable import HejtownikKit

@MainActor
struct FeedModelTests {
    final class Clock {
        var now: Date = TestData.now
    }

    let warsaw: Calendar = {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: "Europe/Warsaw")!
        return calendar
    }()

    func model(
        _ client: FakePostsClient,
        session: FakeSessionClient = FakeSessionClient(.loggedOut),
        store: InMemoryFeedPreferencesStore = InMemoryFeedPreferencesStore(),
        clock: Clock = Clock()
    ) -> FeedModel {
        FeedModel(posts: client, session: session, preferences: store, now: { clock.now }, calendar: warsaw)
    }

    func slugs(_ model: FeedModel) -> [String] { model.items.map(\.slug) }

    func loaded(_ client: FakePostsClient, session: FakeSessionClient = FakeSessionClient(.loggedOut), store: InMemoryFeedPreferencesStore = InMemoryFeedPreferencesStore(), clock: Clock = Clock()) async -> FeedModel {
        let feed = model(client, session: session, store: store, clock: clock)
        feed.start()
        await feed.firstPageTask?.value
        return feed
    }

    @Test func startsInitialThenShowsTheFirstPage() async {
        let client = FakePostsClient()
        client.feedPages[1] = TestData.page(["a", "b", "c"])
        let feed = model(client)
        #expect(feed.loadState == .initial)
        feed.start()
        #expect(feed.loadState == .initial)
        await feed.firstPageTask?.value
        #expect(slugs(feed) == ["a", "b", "c"])
        #expect(feed.loadState == .content)
        #expect(!feed.endReached)
        #expect(client.feedRequests.map(\.page) == [1])
        #expect(client.feedRequests[0].pageSize == 20)
    }

    @Test func anEmptyFirstPageIsEmptyAndStartIsIdempotent() async {
        let client = FakePostsClient()
        client.feedPages[1] = TestData.page([])
        let feed = await loaded(client)
        #expect(feed.loadState == .empty)
        feed.start()
        #expect(client.feedRequests.count == 1)
    }

    @Test func aFailedFirstPageIsAnErrorUntilRetry() async {
        let client = FakePostsClient()
        client.feedPages[1] = .failure(.network)
        let feed = await loaded(client)
        #expect(feed.loadState == .error(.network))
        client.feedPages[1] = TestData.page(["a"])
        feed.retry()
        await feed.firstPageTask?.value
        #expect(feed.loadState == .content)
        #expect(slugs(feed) == ["a"])
    }

    @Test func loadNextAppendsDropsRepeatsAndStopsOnAnEmptyPage() async {
        let client = FakePostsClient()
        client.feedPages[1] = TestData.page(["a", "b"])
        client.feedPages[2] = TestData.page(["b", "c"], page: 2)
        client.feedPages[3] = TestData.page([], page: 3)
        let feed = await loaded(client)
        feed.loadNext()
        #expect(feed.appending)
        await feed.appendTask?.value
        #expect(slugs(feed) == ["a", "b", "c"], "b came back on page 2 and was dropped")
        #expect(!feed.endReached)
        feed.loadNext()
        await feed.appendTask?.value
        #expect(feed.endReached, "an empty page is the only reliable end")
        feed.loadNext()
        #expect(client.feedRequests.map(\.page) == [1, 2, 3])
    }

    @Test func theServersHasNextIsHonouredToo() async {
        let client = FakePostsClient()
        client.feedPages[1] = TestData.page(["a"], hasNext: false)
        let feed = await loaded(client)
        #expect(feed.endReached)
        feed.loadNext()
        #expect(client.feedRequests.count == 1)
    }

    @Test func aFailedNextPageWaitsForRetry() async {
        let client = FakePostsClient()
        client.feedPages[1] = TestData.page(["a"])
        client.feedPages[2] = .failure(.server)
        let feed = await loaded(client)
        feed.loadNext()
        await feed.appendTask?.value
        #expect(feed.appendError == .server)
        #expect(!feed.appending)
        feed.loadNext()
        #expect(client.feedRequests.count == 2, "the list keeps asking while the person sits at the bottom; it must not retry by itself")
        client.feedPages[2] = TestData.page(["b"], page: 2)
        feed.retry()
        await feed.appendTask?.value
        #expect(feed.appendError == nil)
        #expect(slugs(feed) == ["a", "b"])
    }

    @Test func staleAnswerIsDroppedAfterSortChange() async {
        let client = FakePostsClient()
        let gate = Gate()
        client.feedGate = gate
        client.feedResponder = { request in
            request.sorting == .hot ? TestData.page(["hot"]) : TestData.page(["new"])
        }
        let feed = model(client)
        feed.start()
        let stale = feed.firstPageTask
        feed.setSorting(.hot)
        #expect(feed.loadState == .initial)
        await gate.open()
        await stale?.value
        await feed.firstPageTask?.value
        #expect(slugs(feed) == ["hot"], "the answer to the old sort arrived and was dropped")
        #expect(feed.loadState == .content)
        #expect(client.feedRequests.map(\.sorting) == [.newest, .hot])
    }

    @Test func aFailedRefreshKeepsTheOldList() async {
        let client = FakePostsClient()
        client.feedPages[1] = TestData.page(["a", "b"])
        let feed = await loaded(client)
        client.feedPages[1] = .failure(.network)
        await feed.refresh()
        #expect(slugs(feed) == ["a", "b"])
        #expect(feed.refreshError == .network)
        #expect(feed.loadState == .content)
        #expect(!feed.refreshing)
        client.feedPages[1] = TestData.page(["c"])
        feed.retry()
        await feed.firstPageTask?.value
        #expect(slugs(feed) == ["c"])
        #expect(feed.refreshError == nil)
    }

    @Test func aRefreshKeepsTheOldListOnScreenUntilTheNewPageArrives() async {
        let client = FakePostsClient()
        client.feedPages[1] = TestData.page(["a"])
        let feed = await loaded(client)
        let gate = Gate()
        client.feedGate = gate
        client.feedPages[1] = TestData.page(["b"])
        let refresh = Task { await feed.refresh() }
        for _ in 0..<50 where !feed.refreshing { await Task.yield() }
        #expect(feed.refreshing)
        #expect(slugs(feed) == ["a"])
        await gate.open()
        await refresh.value
        #expect(slugs(feed) == ["b"])
        #expect(!feed.refreshing)
    }

    @Test func thePeriodOnlyReachesTheServerForRankedSorts() async {
        let client = FakePostsClient()
        client.feedPages[1] = TestData.page(["a"])
        let feed = await loaded(client)
        #expect(feed.sorting == .newest)
        #expect(!feed.showsPeriod)
        #expect(client.feedRequests[0].period == .all, "Newest with a window would hide older posts for no reason")
        feed.setPeriod(.week)
        #expect(client.feedRequests.count == 1, "remembered, not sent")
        feed.setSorting(.hot)
        await feed.firstPageTask?.value
        #expect(feed.showsPeriod)
        #expect(client.feedRequests[1].sorting == .hot)
        #expect(client.feedRequests[1].period == .week)
        feed.setPeriod(.month)
        await feed.firstPageTask?.value
        #expect(client.feedRequests[2].period == .month)
    }

    @Test func filtersArePersistedAndRestored() async {
        let store = InMemoryFeedPreferencesStore()
        let client = FakePostsClient()
        client.feedPages[1] = TestData.page(["a"])
        let feed = await loaded(client, store: store)
        feed.setSorting(.hot)
        await feed.firstPageTask?.value
        feed.setTags(["#Kotlin ", "kotlin", "x y", "", "swift_ui"])
        await feed.firstPageTask?.value
        #expect(feed.tags == ["kotlin", "swift_ui"])
        #expect(client.feedRequests.last?.tags == ["kotlin", "swift_ui"])
        let again = model(FakePostsClient(), store: store)
        #expect(again.sorting == .hot)
        #expect(again.tags == ["kotlin", "swift_ui"])
        feed.filterByTag("kawa")
        await feed.firstPageTask?.value
        #expect(feed.tags == ["kawa"])
        feed.clearTags()
        await feed.firstPageTask?.value
        #expect(feed.tags == [])
    }

    @Test func aGuestCannotLikeAndIsSentToTheLogin() async {
        let client = FakePostsClient()
        client.feedPages[1] = .success(FeedPage(items: [TestData.post("a", numLikes: 5)], page: 1, hasNext: false))
        let feed = await loaded(client)
        var askedToLogIn = false
        feed.toggleLike(slug: "a", wantsLiked: true, onRequireLogin: { askedToLogIn = true })
        #expect(askedToLogIn)
        #expect(client.likeCalls.isEmpty)
        #expect(feed.items[0].card.liked == false)
        #expect(feed.items[0].card.likeCount == 5)
    }

    @Test func likesAreOptimisticAndRolledBackOnARealFailure() async {
        let client = FakePostsClient()
        client.feedPages[1] = .success(FeedPage(items: [TestData.post("a", numLikes: 5)], page: 1, hasNext: false))
        let feed = await loaded(client, session: FakeSessionClient(.loggedIn("kasia")))
        client.likeResult = .failure(.server)
        feed.toggleLike(slug: "a", wantsLiked: true, onRequireLogin: {})
        #expect(feed.items[0].card.liked)
        #expect(feed.items[0].card.likeCount == 6)
        await feed.likeTasks["a"]?.value
        #expect(!feed.items[0].card.liked, "put back")
        #expect(feed.items[0].card.likeCount == 5)
        #expect(client.likeCalls == ["a"])

        client.likeResult = .failure(.conflict)
        feed.toggleLike(slug: "a", wantsLiked: true, onRequireLogin: {})
        await feed.likeTasks["a"]?.value
        #expect(feed.items[0].card.liked, "already liked on the server is what the person asked for")
        #expect(feed.items[0].card.likeCount == 6)

        client.unlikeResult = .failure(.notFound)
        feed.toggleLike(slug: "a", wantsLiked: false, onRequireLogin: {})
        await feed.likeTasks["a"]?.value
        #expect(!feed.items[0].card.liked)
        #expect(feed.items[0].card.likeCount == 5)
        #expect(client.unlikeCalls == ["a"])
    }

    @Test func aSecondTapWhileTheFirstIsInFlightIsIgnored() async {
        let client = FakePostsClient()
        client.feedPages[1] = .success(FeedPage(items: [TestData.post("a", numLikes: 5)], page: 1, hasNext: false))
        let feed = await loaded(client, session: FakeSessionClient(.loggedIn("kasia")))
        let gate = Gate()
        client.likeGate = gate
        feed.toggleLike(slug: "a", wantsLiked: true, onRequireLogin: {})
        feed.toggleLike(slug: "a", wantsLiked: false, onRequireLogin: {})

        for _ in 0..<200 where client.likeCalls.isEmpty { await Task.yield() }
        #expect(client.likeCalls == ["a"])
        #expect(client.unlikeCalls.isEmpty)
        await gate.open()
        await feed.likeTasks["a"]?.value
        #expect(feed.items[0].card.liked)
    }

    @Test func revealIsPerPostAndSurvivesARefresh() async {
        let store = InMemoryFeedPreferencesStore()
        let client = FakePostsClient()
        client.feedPages[1] = .success(FeedPage(items: [TestData.post("n1", excerpt: "tajne", nsfw: true), TestData.post("n2", excerpt: "tajne", nsfw: true)], page: 1, hasNext: false))
        let feed = await loaded(client, store: store)
        #expect(feed.items[0].card.maskReason == "Treści 18+")
        #expect(feed.items[0].card.excerpt == "")
        feed.reveal(slug: "n1")
        #expect(feed.items[0].card.maskReason == nil)
        #expect(feed.items[0].card.excerpt == "tajne")
        #expect(feed.items[1].card.maskReason == "Treści 18+", "revealing one post reveals nothing else")
        await feed.refresh()
        #expect(feed.items[0].card.maskReason == nil, "a refresh keeps it revealed")
        #expect(feed.items[1].card.maskReason == "Treści 18+")
        #expect(store.value.revealed == ["n1"])
    }

    @Test func relabelRecomputesAgesWithoutARequest() async {
        let client = FakePostsClient()
        client.feedPages[1] = TestData.page(["a"])
        let clock = Clock()
        let feed = await loaded(client, clock: clock)
        #expect(feed.items[0].card.timeLabel == "2 godz. temu")
        clock.now = TestData.now.addingTimeInterval(26 * 3_600)
        feed.relabel()
        #expect(feed.items[0].card.timeLabel == "wczoraj")
        #expect(client.feedRequests.count == 1)
    }
}
