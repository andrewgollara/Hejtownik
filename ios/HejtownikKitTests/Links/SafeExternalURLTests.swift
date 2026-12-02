import Testing
@testable import HejtownikKit

struct SafeExternalURLTests {
    func rejected(_ raw: String) -> Bool { SafeExternalURL.validate(raw) == nil }

    @Test func httpHttpsAndMailtoPassUnchanged() {
        for url in ["https://www.hejto.pl/wpis/abc", "http://example.com", "https://example.com:8443/a/b?c=d&e=f#frag",
                    "https://medium.com/@kasia/post", "https://example.com/?email=kasia@example.com", "https://example.com/#@frag",
                    "https://example.com/zażółć%20gęślą", "mailto:kasia@example.com", "mailto:kasia@example.com?subject=Hej"] {
            #expect(SafeExternalURL.validate(url) == url, Comment(rawValue: url))
        }
    }

    @Test func theSchemeIsMatchedCaseInsensitivelyAndLowerCased() {
        #expect(SafeExternalURL.validate("HTTPS://Example.com/Path") == "https://Example.com/Path")
        #expect(SafeExternalURL.validate("HtTp://example.com") == "http://example.com")
        #expect(SafeExternalURL.validate("MAILTO:A@B.pl") == "mailto:A@B.pl")
    }

    @Test func whitespaceAndControlCharactersAroundTheUrlAreTrimmed() {
        #expect(SafeExternalURL.validate("  https://example.com/\n") == "https://example.com/")
        #expect(SafeExternalURL.validate("\u{0000}\t https://example.com/\u{0085}") == "https://example.com/")
    }

    @Test func everyOtherSchemeIsRejected() {
        for url in ["javascript:alert(1)", "javascript://https://example.com/%0Aalert(1)", "vbscript:msgbox(1)",
                    "data:text/html;base64,PHNjcmlwdD5hbGVydCgxKTwvc2NyaXB0Pg==", "intent://scan/#Intent;scheme=zxing;end",
                    "file:///etc/hosts", "tel:+48123456789", "sms:+48123456789", "ftp://example.com/file", "about:blank",
                    "JaVaScRiPt:alert(1)", "FILE:///etc/hosts", "Data:text/html,x", "x-apple-reminderkit://x", "shortcuts://run"] {
            #expect(rejected(url), Comment(rawValue: url))
        }
    }

    @Test func whitespaceAndControlCharacterTricksAreRejected() {
        for url in [" javascript:alert(1)", "\tjavascript:alert(1)", "\u{0000}javascript:alert(1)", "java\tscript:alert(1)",
                    "java\nscript:alert(1)", "java\u{0000}script:alert(1)", "javascript\u{0000}:alert(1)", "\u{200B}javascript:alert(1)",
                    "java\u{200B}script:alert(1)", "\u{FEFF}javascript:alert(1)", "https\n://example.com", "https://exa mple.com",
                    "https://example.com/a\nb", "https://example.com/a\u{0000}b", "https://exam\u{200B}ple.com",
                    "https://example.com/\u{202E}gpj.exe", "https://example.com/a\u{2028}b", "https://example.com/a\u{00A0}b"] {
            #expect(rejected(url), Comment(rawValue: url))
        }
    }

    @Test func relativeSchemelessAndHostlessInputIsRejected() {
        for url in ["", "   ", "\n", "/wpis/abc", "//example.com/x", "example.com", "www.hejto.pl", "#top", "?q=1", "javascript",
                    "https://", "https:///x", "http://?q=1", "http://#x", "https:example.com", "https:/example.com",
                    "https:\\\\example.com", "http://:80/", "mailto:", "mailto: ",
                    "javascript&colon;alert(1)", "java%73cript:alert(1)", "&#106;avascript:alert(1)", "1http://example.com", "+https://example.com"] {
            #expect(rejected(url), Comment(rawValue: url))
        }
    }

    @Test func userinfoInTheAuthorityIsRejected() {
        for url in ["https://good@evil", "https://good@evil/", "https://good.example@evil.example/path", "http://good.example:443@evil.example/",
                    "https://user:secret@example.com/", "https://user:@example.com", "https://@example.com", "https://a@b@example.com/",
                    "https://good.example\\@evil.example/", "HTTPS://good.example@evil.example", "https://[::1]@evil.example/"] {
            #expect(rejected(url), Comment(rawValue: url))
        }
    }

    @Test func anAtSignAfterTheAuthorityIsJustPathOrQuery() {
        #expect(SafeExternalURL.validate("https://example.com/@kasia?x=a@b#c@d") == "https://example.com/@kasia?x=a@b#c@d")
        #expect(SafeExternalURL.validate("https://example.com?x=a@b") == "https://example.com?x=a@b")
        #expect(SafeExternalURL.validate("https://example.com#@x") == "https://example.com#@x")
        #expect(SafeExternalURL.validate("https://[::1]/x") == "https://[::1]/x")
    }
}
