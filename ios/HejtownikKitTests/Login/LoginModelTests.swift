import Testing
@testable import HejtownikKit

@MainActor
struct LoginModelTests {
    @Test func cannotSubmitWithoutBothFields() {
        let model = LoginModel(client: FakeSessionClient())
        #expect(!model.canSubmit)
        model.username = "kasia"
        #expect(!model.canSubmit)
        model.password = "x"
        #expect(model.canSubmit)
        model.username = "   "
        #expect(!model.canSubmit)
    }

    @Test func submitSendsTheTrimmedUsernameTheRawPasswordAndTheToggle() async {
        let client = FakeSessionClient()
        let model = LoginModel(client: client)
        model.username = "  kasia "
        model.password = " ta jne "
        model.rememberPassword = false
        await model.submit()
        #expect(client.loginCalls.count == 1)
        #expect(client.loginCalls[0].username == "kasia")
        #expect(client.loginCalls[0].password == " ta jne ", "a password is never trimmed")
        #expect(client.loginCalls[0].remember == false)
    }

    @Test func rememberPasswordIsOnByDefault() async {
        let client = FakeSessionClient()
        let model = LoginModel(client: client)
        model.username = "kasia"
        model.password = "x"
        await model.submit()
        #expect(client.loginCalls[0].remember == true)
    }

    @Test func aSuccessClearsThePasswordAndShowsNoMessage() async {
        let model = LoginModel(client: FakeSessionClient())
        model.username = "kasia"
        model.password = "x"
        await model.submit()
        #expect(model.password == "")
        #expect(model.message == nil)
        #expect(!model.isSubmitting)
    }

    @Test func aFailureShowsItsTypedSentence() async {
        let client = FakeSessionClient()
        client.loginOutcome = .failure(.invalidCredentials)
        let model = LoginModel(client: client)
        model.username = "kasia"
        model.password = "zle"
        await model.submit()
        #expect(model.message == .invalidCredentials)
        #expect(model.message?.message == "Nieprawidłowy login lub hasło.")
        #expect(model.password == "zle", "the person corrects it, not retypes it")
    }

    @Test func aNetworkFailureShowsTheNetworkSentenceOnly() async {
        let client = FakeSessionClient()
        client.loginOutcome = .failure(.network)
        let model = LoginModel(client: client)
        model.username = "kasia"
        model.password = "x"
        await model.submit()
        #expect(model.message?.message == "Brak połączenia z siecią.")
    }

    @Test func theLogoutReasonShowsUntilASubmit() async {
        let model = LoginModel(client: FakeSessionClient(), logoutReason: .rateLimited)
        #expect(model.message == .rateLimited)
        model.clearMessage()
        #expect(model.message == nil)
        let again = LoginModel(client: FakeSessionClient(), logoutReason: .botProtection)
        again.username = "kasia"
        again.password = "x"
        await again.submit()
        #expect(again.message == nil)
    }

    @Test func aSecondSubmitWhileOneIsInFlightIsIgnored() async {
        let client = FakeSessionClient()
        let gate = Gate()
        client.loginGate = gate
        let model = LoginModel(client: client)
        model.username = "kasia"
        model.password = "x"
        let first = Task { await model.submit() }
        for _ in 0..<50 where !model.isSubmitting { await Task.yield() }
        #expect(model.isSubmitting)
        #expect(!model.canSubmit)
        for _ in 0..<200 where client.loginCalls.isEmpty { await Task.yield() }
        await model.submit()
        #expect(client.loginCalls.count == 1)
        await gate.open()
        await first.value
        #expect(!model.isSubmitting)
    }
}
