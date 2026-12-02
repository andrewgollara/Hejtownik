import Testing
@testable import HejtownikKit

@MainActor
struct RootModelTests {
    @Test func splashUntilCoreHasRestoredTheSession() {
        let client = FakeSessionClient(.unknown)
        let model = RootModel(client: client, guestStore: InMemoryGuestFlagStore())
        model.start()
        #expect(model.screen == .splash)
        client.push(.loggedOut)
        #expect(model.screen == .login(reason: nil))
    }

    @Test func aStoredSessionGoesStraightToMainWithoutFlashingTheLogin() {
        let client = FakeSessionClient(.unknown)
        let model = RootModel(client: client, guestStore: InMemoryGuestFlagStore())
        model.start()
        client.push(.loggedIn("kasia"))
        #expect(model.screen == .main(username: "kasia"))
    }

    @Test func anInvoluntaryLogoutShowsItsReason() {
        let client = FakeSessionClient(.loggedIn("kasia"))
        let model = RootModel(client: client, guestStore: InMemoryGuestFlagStore())
        model.start()
        client.push(SessionInfo(kind: .loggedOut, logoutReason: .invalidCredentials))
        #expect(model.screen == .login(reason: .invalidCredentials))
    }

    @Test func guestModeSkipsTheLoginAndIsRemembered() {
        let store = InMemoryGuestFlagStore()
        let client = FakeSessionClient(.loggedOut)
        let model = RootModel(client: client, guestStore: store)
        model.start()
        #expect(model.screen == .login(reason: nil))
        model.browseAsGuest()
        #expect(model.screen == .main(username: nil))
        #expect(store.value == true)
        let again = RootModel(client: client, guestStore: store)
        again.start()
        #expect(again.screen == .main(username: nil), "a relaunch stays in guest mode")
    }

    @Test func showLoginLeavesGuestMode() {
        let store = InMemoryGuestFlagStore(true)
        let model = RootModel(client: FakeSessionClient(.loggedOut), guestStore: store)
        model.start()
        #expect(model.screen == .main(username: nil))
        model.showLogin()
        #expect(model.screen == .login(reason: nil))
        #expect(store.value == false)
    }

    @Test func logoutClearsGuestModeAndTellsTheClient() async {
        let store = InMemoryGuestFlagStore(true)
        let client = FakeSessionClient(.loggedIn("kasia"))
        let model = RootModel(client: client, guestStore: store)
        model.start()
        model.logout()
        for _ in 0..<50 where client.logoutCalls == 0 { await Task.yield() }
        #expect(client.logoutCalls == 1)
        #expect(store.value == false)
        #expect(model.screen == .login(reason: nil))
    }

    @Test func startIsIdempotentAndStopCancels() {
        let client = FakeSessionClient(.loggedOut)
        let model = RootModel(client: client, guestStore: InMemoryGuestFlagStore())
        model.start()
        model.start()
        #expect(client.observerCount == 1)
        model.stop()
        #expect(client.observerCount == 0)
    }
}
