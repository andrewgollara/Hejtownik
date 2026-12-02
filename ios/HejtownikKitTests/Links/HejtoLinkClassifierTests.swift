import Testing
@testable import HejtownikKit

struct HejtoLinkClassifierTests {
    func classify(_ s: String) -> HejtoLink { HejtoLinkClassifier.classify(s) }

    @Test func mentionsAsHejtoWritesThem() {
        #expect(classify("/uzytkownik/kasia") == .mention(username: "kasia"))
        #expect(classify("/uzytkownik/kasia/") == .mention(username: "kasia"))
        #expect(classify("https://www.hejto.pl/uzytkownik/kasia?ref=app#top") == .mention(username: "kasia"))
        #expect(classify("/uzytkownik/%C5%82ucja") == .mention(username: "łucja"))
        #expect(classify("HTTPS://www.Hejto.pl/uzytkownik/kasia") == .mention(username: "kasia"))
        #expect(classify("uzytkownik/kasia") == .mention(username: "kasia"))
    }

    @Test func hashtagsAsHejtoWritesThem() {
        #expect(classify("https://www.hejto.pl/tag/programowanie") == .tag("programowanie"))
        #expect(classify("/tag/kotlin") == .tag("kotlin"))
        #expect(classify("/tag/kotlin/") == .tag("kotlin"))
        #expect(classify("https://www.hejto.pl/tag/kotlin?sort=new#top") == .tag("kotlin"))
        #expect(classify("https://hejto.pl/tag/%C5%9Bwi%C4%85teczne/") == .tag("świąteczne"))
        #expect(classify("http://HEJTO.PL/tag/kotlin") == .tag("kotlin"))
        #expect(classify("/tag/c++") == .tag("c++"), "a plus in a path segment is a literal plus")
        #expect(classify("/tag/100%") == .tag("100%"), "a malformed escape falls back to the raw segment")
        #expect(classify("//www.hejto.pl/tag/kotlin") == .tag("kotlin"))
        #expect(classify("  https://www.hejto.pl/tag/kotlin  ") == .tag("kotlin"))
    }

    @Test func postsOnHejtoOpenInTheApp() {
        #expect(classify("/wpis/abc") == .post(slug: "abc"))
        #expect(classify("/wpis/abc/") == .post(slug: "abc"))
        #expect(classify("wpis/abc") == .post(slug: "abc"))
        #expect(classify("https://www.hejto.pl/wpis/abc-123?ref=app#komentarze") == .post(slug: "abc-123"))
        #expect(classify("http://HEJTO.PL/wpis/abc") == .post(slug: "abc"))
        #expect(classify("/wpis/za%C5%BC%C3%B3%C5%82%C4%87") == .post(slug: "zażółć"))
        #expect(classify("/wpis/ala%2Dma") == .post(slug: "ala-ma"))
        for slug in ["ala-ma-kota", "Ala_ma.kota~2", "a1b2c3", "a.b", "...a", "a..b"] {
            #expect(classify("/wpis/\(slug)") == .post(slug: slug), Comment(rawValue: slug))
        }
    }

    @Test func aSlugOutsideTheSlugCharacterSetStaysExternal() {
        for junk in ["/wpis/a+b", "/wpis/100%", "/wpis/a%25b", "/wpis/%252F", "/wpis/a%3Fb", "/wpis/a%23b", "/wpis/a%5Cb",
                     "/wpis/a%3Cb", "/wpis/a%40b", "/wpis/a%27b", "/wpis/a,b", "/wpis/a;b", "/wpis/a:b", "/wpis/a%E2%80%8Bb",
                     "/wpis/.", "/wpis/..", "/wpis/%2e", "/wpis/%2E%2E", "/wpis/.%2e",
                     "/wpis/%2F", "/wpis/a%2Fb", "/wpis/%00", "/wpis/a%0Ab", "/wpis/%20", "/wpis/a%20b"] {
            #expect(classify(junk) == .external("https://www.hejto.pl" + junk), Comment(rawValue: junk))
        }
    }

    @Test func junkAfterWpisAndOtherHejtoPathsStayExternal() {
        for junk in ["/wpis/", "/wpis", "/wpis/a/b", "/wpis/a/komentarze", "/wpis//", "/wpisy/abc", "/uzytkownik/", "/tag/x/y"] {
            #expect(classify(junk) == .external("https://www.hejto.pl" + junk), Comment(rawValue: junk))
        }
        #expect(classify("https://www.hejto.pl") == .external("https://www.hejto.pl"))
    }

    @Test func foreignHostsAreExternalEvenWithHejtoLookingPaths() {
        #expect(classify("https://example.com/tag/x") == .external("https://example.com/tag/x"))
        #expect(classify("https://nothejto.pl/uzytkownik/x") == .external("https://nothejto.pl/uzytkownik/x"))
        #expect(classify("https://example.com/wpis/abc") == .external("https://example.com/wpis/abc"))
        #expect(classify("mailto:ktos@example.com") == .external("mailto:ktos@example.com"))
        #expect(classify("//example.com/a?b=c") == .external("https://example.com/a?b=c"))
        #expect(classify("https://example.com/a?b=c#d") == .external("https://example.com/a?b=c#d"))
    }
}
