import Testing
@testable import HejtownikKit

struct PolishPluralTests {
    @Test func oneIsOnlyExactlyOne() {
        #expect(PolishPlural.form(1) == .one)
        #expect(PolishPlural.form(-1) == .one)
        #expect(PolishPlural.form(21) == .many, "21 komentarzy, not komentarz")
        #expect(PolishPlural.form(101) == .many)
    }

    @Test func fewIsTwoToFourExceptTheTeens() {
        for n in [2, 3, 4, 22, 23, 24, 32, 102, 1002] { #expect(PolishPlural.form(n) == .few, "n=\(n)") }
        for n in [12, 13, 14, 112, 1012] { #expect(PolishPlural.form(n) == .many, "n=\(n)") }
    }

    @Test func manyCoversZeroFiveToTwentyAndTheRest() {
        for n in [0, 5, 6, 9, 10, 11, 15, 19, 20, 25, 30, 100, 111, 1000] { #expect(PolishPlural.form(n) == .many, "n=\(n)") }
    }

    @Test func spellsTheSpecExamples() {
        #expect(PolishPlural.comments(1) == "1 komentarz")
        #expect(PolishPlural.comments(2) == "2 komentarze")
        #expect(PolishPlural.comments(5) == "5 komentarzy")
        #expect(PolishPlural.comments(22) == "22 komentarze")
        #expect(PolishPlural.comments(0) == "0 komentarzy")
        #expect(PolishPlural.replies(1) == "1 odpowiedź")
        #expect(PolishPlural.replies(2) == "2 odpowiedzi")
        #expect(PolishPlural.replies(5) == "5 odpowiedzi")
        #expect(PolishPlural.likes(1) == "1 polubienie")
        #expect(PolishPlural.likes(3) == "3 polubienia")
        #expect(PolishPlural.likes(12) == "12 polubień")
    }
}
