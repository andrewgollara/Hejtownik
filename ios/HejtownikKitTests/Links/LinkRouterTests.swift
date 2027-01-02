import Foundation
import Testing
@testable import HejtownikKit

struct LinkRouterTests {
    @Test func aPostLinkOpensThePostInTheApp() {
        #expect(LinkRouter.action(for: .post(slug: "abc")) == .openPost(slug: "abc"))
    }

    @Test func anAllowedExternalLinkOpensTheNormalisedUrl() {
        #expect(LinkRouter.action(for: .external(" HTTPS://www.hejto.pl/x ")) == .openExternal(URL(string: "https://www.hejto.pl/x")!))
        #expect(LinkRouter.action(for: .external("mailto:kasia@example.com")) == .openExternal(URL(string: "mailto:kasia@example.com")!))
    }

    @Test func aRefusedExternalLinkIsIgnored() {
        for raw in ["javascript:alert(1)", "file:///etc/hosts", "https://good@evil.example/", "java\tscript:alert(1)"] {
            #expect(LinkRouter.action(for: .external(raw)) == .ignore, Comment(rawValue: raw))
        }
    }

    @Test func mentionsAndTagsOpenTheirScreensInTheApp() {
        #expect(LinkRouter.action(for: .mention(username: "kasia")) == .openProfile(username: "kasia"))
        #expect(LinkRouter.action(for: .tag("kotlin")) == .openTag("kotlin"))
    }
}
