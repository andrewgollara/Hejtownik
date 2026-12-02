import Foundation
import Testing
@testable import HejtownikKit

struct HejtoMarkdownTests {
    func text(_ markdown: String) -> String { String(HejtoMarkdown.render(markdown).characters) }
    func links(_ markdown: String) -> [String] { HejtoMarkdown.links(in: HejtoMarkdown.render(markdown)).map(\.absoluteString) }

    @Test func aMentionReadsAsTheHandleAndLinksToTheAbsoluteProfileUrl() {
        let markdown = "Cześć [@kasia](/uzytkownik/kasia)!"
        #expect(text(markdown) == "Cześć @kasia!")
        #expect(links(markdown) == ["https://www.hejto.pl/uzytkownik/kasia"])
        #expect(HejtoLinkClassifier.classify(links(markdown)[0]) == .mention(username: "kasia"))
    }

    @Test func anEscapedHashtagShowsAPlainHashAndClassifiesAsATag() {
        let markdown = "[\\#kotlin](https://www.hejto.pl/tag/kotlin)"
        #expect(text(markdown) == "#kotlin")
        #expect(links(markdown).count == 1)
        #expect(HejtoLinkClassifier.classify(links(markdown)[0]) == .tag("kotlin"))
    }

    @Test func escapedParenthesesLoseTheirBackslash() {
        #expect(text("zobacz \\(prawie\\) wszystko") == "zobacz (prawie) wszystko")
    }

    @Test func lineBreaksAreKept() {
        #expect(text("pierwsza\ndruga") == "pierwsza\ndruga")
    }

    @Test func htmlEntitiesAreDecodedByTheParser() {
        #expect(text("Tom &amp; Jerry") == "Tom & Jerry")
    }

    @Test func invisibleCharactersAreStripped() {
        #expect(text("\u{FEFF}Tytuł\u{200B}") == "Tytuł")
    }

    @Test func emojiShortcodesAndPlainTextStayVerbatim() {
        #expect(text("no nie :confounded: wcale") == "no nie :confounded: wcale")
        #expect(text("Ala ma kota") == "Ala ma kota")
    }
}
