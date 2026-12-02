import Testing
@testable import HejtownikKit

@MainActor
struct ComposeModelTests {
    private func model(_ client: FakePostsClient = FakePostsClient(), loggedIn: Bool = true) -> ComposeModel {
        ComposeModel(posts: client, session: FakeSessionClient(loggedIn ? .loggedIn("kasia") : .loggedOut))
    }

    @Test func aNewPostNeedsACommunityAndText() {
        let compose = model()
        #expect(compose.missing == "Wybierz społeczność.")
        compose.community = CommunityOption(slug: "ogolna", name: "Ogólna")
        #expect(compose.missing == "Napisz treść wpisu.")
        compose.content = "  \n "
        #expect(!compose.canSend)
        compose.content = "Cześć #kotlin"
        #expect(compose.missing == nil)
        #expect(compose.canSend)
    }

    @Test func aLinkPostNeedsATitleAndAnHttpsAddress() {
        let compose = model()
        compose.community = CommunityOption(slug: "ogolna", name: "Ogólna")
        compose.kind = .link
        compose.content = "Opis"
        #expect(compose.missing == "Podaj tytuł znaleziska.")
        compose.title = "Tytuł"
        compose.link = "http://example.com"
        #expect(compose.missing == "Podaj adres zaczynający się od https://.")
        compose.link = "https://user:pw@example.com"
        #expect(compose.missing != nil)
        compose.link = "https://example.com/a"
        #expect(compose.missing == nil)
    }

    @Test func sendingSendsADiscussionAndEndsSent() async {
        let client = FakePostsClient()
        let compose = model(client)
        compose.community = CommunityOption(slug: "ogolna", name: "Ogólna")
        compose.content = "Treść"
        compose.nsfw = true
        compose.send()
        for _ in 0..<200 where compose.phase == .sending { await Task.yield() }
        #expect(compose.phase == .sent)
        #expect(client.writeCalls == ["createPost ogolna title=- link=- nsfw=true Treść"])
    }

    @Test func aFailureKeepsTheTextAndCanBeDismissed() async {
        let client = FakePostsClient()
        client.writeResult = .failure(.validation)
        let compose = model(client)
        compose.community = CommunityOption(slug: "ogolna", name: "Ogólna")
        compose.content = "Treść"
        compose.send()
        for _ in 0..<200 where compose.phase == .sending { await Task.yield() }
        #expect(compose.phase == .failed(.validation))
        #expect(compose.content == "Treść")
        compose.dismissFailure()
        #expect(compose.phase == .editing)
    }

    @Test func aGuestCannotSend() {
        let client = FakePostsClient()
        let compose = model(client, loggedIn: false)
        compose.community = CommunityOption(slug: "ogolna", name: "Ogólna")
        compose.content = "Treść"
        compose.send()
        #expect(compose.phase == .failed(.unauthorized))
        #expect(client.writeCalls.isEmpty)
    }

    @Test func communitiesAreLoadedForThePicker() async {
        let compose = model()
        compose.loadCommunities()
        for _ in 0..<200 where compose.communities.isEmpty { await Task.yield() }
        #expect(compose.communities.map(\.slug) == ["ogolna"])
    }
}
