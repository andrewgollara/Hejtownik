import Foundation
import Testing
@testable import HejtownikKit

@MainActor
struct SocialModelsTests {
    func item(_ uuid: String, read: Bool = false, type: String = "like", sender: String? = "marek_k") -> NotificationItem {
        NotificationItem(uuid: uuid, type: type, senderName: sender, createdAt: TestData.now.addingTimeInterval(-600), isRead: read)
    }

    func settle(_ task: Task<Void, Never>?) async { await task?.value }

    @Test func notificationsLoadForALoggedInViewerAndNotForAGuest() async {
        let social = FakeSocialClient()
        social.notificationPages[1] = .success(NotificationPage(items: [item("n1"), item("n2", read: true)], page: 1, hasNext: false))
        let guest = NotificationsModel(social: social, session: FakeSessionClient(.loggedOut), now: { TestData.now })
        guest.refresh()
        #expect(social.notificationRequests.isEmpty)
        let model = NotificationsModel(social: social, session: FakeSessionClient(.loggedIn("kasia")), now: { TestData.now })
        model.refresh()
        await settle(model.task)
        #expect(model.items.map(\.uuid) == ["n1", "n2"])
        #expect(model.unreadCount == 1)
        #expect(model.state == .loaded)
        #expect(model.timeLabel(for: model.items[0]) == "10 min temu")
    }

    @Test func aFailedFirstLoadShowsTheErrorAndALaterFailureKeepsTheList() async {
        let social = FakeSocialClient()
        social.notificationPages[1] = .failure(.server)
        let model = NotificationsModel(social: social, session: FakeSessionClient(.loggedIn("kasia")), now: { TestData.now })
        model.refresh()
        await settle(model.task)
        #expect(model.state == .failed(.server))
        social.notificationPages[1] = .success(NotificationPage(items: [item("n1")], page: 1, hasNext: false))
        model.refresh()
        await settle(model.task)
        social.notificationPages[1] = .failure(.network)
        model.refresh()
        await settle(model.task)
        #expect(model.items.map(\.uuid) == ["n1"])
        #expect(model.actionError == .network)
    }

    @Test func pagingAppendsAndDropsDuplicates() async {
        let social = FakeSocialClient()
        social.notificationPages[1] = .success(NotificationPage(items: [item("n1")], page: 1, hasNext: true))
        social.notificationPages[2] = .success(NotificationPage(items: [item("n1"), item("n2")], page: 2, hasNext: false))
        let model = NotificationsModel(social: social, session: FakeSessionClient(.loggedIn("kasia")), now: { TestData.now })
        model.refresh()
        await settle(model.task)
        model.loadNext()
        await settle(model.task)
        #expect(model.items.map(\.uuid) == ["n1", "n2"])
        #expect(!model.hasNext)
        #expect(social.notificationRequests == [1, 2])
    }

    @Test func markAllReadIsOptimisticAndRolledBackOnAFailure() async {
        let social = FakeSocialClient()
        social.notificationPages[1] = .success(NotificationPage(items: [item("n1"), item("n2")], page: 1, hasNext: false))
        let model = NotificationsModel(social: social, session: FakeSessionClient(.loggedIn("kasia")), now: { TestData.now })
        model.refresh()
        await settle(model.task)
        model.markAllRead()
        #expect(model.unreadCount == 0)
        await settle(model.task)
        #expect(social.writeCalls == ["markAllRead"])
        social.writeResult = .failure(.server)
        model.refresh()
        await settle(model.task)
        social.notificationPages[1] = .success(NotificationPage(items: [item("n3")], page: 1, hasNext: false))
        model.refresh()
        await settle(model.task)
        model.markAllRead()
        await settle(model.task)
        #expect(model.unreadCount == 1, "a refused write puts the unread state back")
        #expect(model.actionError == .server)
    }

    @Test func theSentenceNamesTheSenderAndWhatHappened() {
        #expect(NotificationText.sentence(for: item("a", type: "comment")) == "marek_k skomentował(a)")
        #expect(NotificationText.sentence(for: item("a", type: "post_like")) == "marek_k polubił(a) Twój wpis")
        #expect(NotificationText.sentence(for: item("a", type: "mention")) == "marek_k wspomniał(a) o Tobie")
        #expect(NotificationText.sentence(for: item("a", type: "user_follow")) == "marek_k obserwuje Cię")
        #expect(NotificationText.sentence(for: item("a", type: "weird", sender: nil)) == "Ktoś: nowe powiadomienie")
    }

    @Test func aProfileLoadsAndKnowsIfItIsTheViewers() async {
        let social = FakeSocialClient()
        social.profileResults["kasia"] = .success(ProfileInfo(username: "kasia", numPosts: 3))
        let model = ProfileModel(username: "kasia", social: social, session: FakeSessionClient(.loggedIn("Kasia")))
        model.load()
        await settle(model.task)
        #expect(model.profile?.numPosts == 3)
        #expect(model.isSelf)
        #expect(!model.canInteract)
    }

    @Test func followAndBlockAreOptimisticAndRolledBack() async {
        let social = FakeSocialClient()
        social.profileResults["marek_k"] = .success(ProfileInfo(username: "marek_k"))
        let model = ProfileModel(username: "marek_k", social: social, session: FakeSessionClient(.loggedIn("kasia")))
        model.load()
        await settle(model.task)
        model.toggleFollow(onRequireLogin: {})
        #expect(model.profile?.isFollowed == true)
        await settle(model.task)
        #expect(social.writeCalls == ["followUser marek_k true"])
        social.writeResult = .failure(.server)
        model.toggleBlock(onRequireLogin: {})
        #expect(model.profile?.isBlocked == true)
        await settle(model.task)
        #expect(model.profile?.isBlocked == false)
        #expect(model.actionError == .server)
    }

    @Test func aGuestIsSentToTheLoginForFollow() {
        let model = ProfileModel(username: "marek_k", social: FakeSocialClient(), session: FakeSessionClient(.loggedOut))
        var asked = 0
        model.toggleFollow(onRequireLogin: { asked += 1 })
        #expect(asked == 1)
    }

    @Test func aShortQueryDoesNotSearch() {
        let social = FakeSocialClient()
        let model = SearchModel(social: social, session: FakeSessionClient(.loggedOut))
        model.query = "a"
        model.search()
        #expect(social.searches.isEmpty)
        #expect(model.tooShort)
    }

    @Test func eachModeAsksItsOwnEndpoint() async {
        let social = FakeSocialClient()
        social.postSearchResults["kotlin"] = .success(FeedPage(items: [TestData.post("a")], page: 1, hasNext: false))
        social.userSearchResults["kotlin"] = .success([ProfileInfo(username: "kotlinek")])
        social.tagResults = .success([TagInfo(name: "kotlin", numPosts: 5)])
        let model = SearchModel(social: social, session: FakeSessionClient(.loggedOut))
        model.query = " kotlin "
        model.search()
        await model.task?.value
        #expect(model.posts.map(\.slug) == ["a"])
        model.mode = .users
        model.search()
        await model.task?.value
        #expect(model.users.map(\.username) == ["kotlinek"])
        model.mode = .tags
        model.search()
        await model.task?.value
        #expect(model.tags.map(\.name) == ["kotlin"])
        #expect(social.searches == ["posts kotlin 1", "users kotlin 1", "tags kotlin 1"])
    }

    @Test func tagsListWithoutAQueryAndFollowingIsOptimistic() async {
        let social = FakeSocialClient()
        social.tagResults = .success([TagInfo(name: "swift", numFollows: 2)])
        let model = SearchModel(social: social, session: FakeSessionClient(.loggedIn("kasia")))
        model.mode = .tags
        model.search()
        await model.task?.value
        #expect(social.searches == ["tags - 1"])
        model.toggleTag(model.tags[0], onRequireLogin: {})
        #expect(model.tags[0].isFollowed)
        #expect(model.tags[0].numFollows == 3)
        for _ in 0..<200 where social.writeCalls.isEmpty { await Task.yield() }
        #expect(social.writeCalls == ["followTag swift true"])
    }

    @Test func anOlderSearchAnswerNeverReplacesANewerOne() async {
        let social = FakeSocialClient()
        social.userSearchResults["ab"] = .success([ProfileInfo(username: "old")])
        social.userSearchResults["abc"] = .success([ProfileInfo(username: "new")])
        let model = SearchModel(social: social, session: FakeSessionClient(.loggedOut))
        model.mode = .users
        model.query = "ab"
        model.search()
        let first = model.task
        model.query = "abc"
        model.search()
        await first?.value
        await model.task?.value
        #expect(model.users.map(\.username) == ["new"])
    }
}
