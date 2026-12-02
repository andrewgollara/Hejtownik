import Testing
@testable import HejtownikKit

struct InitialsTests {
    @Test func oneWordTakesTwoLetters() {
        #expect(Initials.of("kasia") == "KA")
        #expect(Initials.of("x") == "X")
    }

    @Test func twoPartsTakeOneLetterEach() {
        #expect(Initials.of("jan_kowalski") == "JK")
        #expect(Initials.of("Jan Kowalski") == "JK")
        #expect(Initials.of("anna.maria-nowak") == "AM")
    }

    @Test func blankIsAQuestionMark() {
        #expect(Initials.of("") == "?")
        #expect(Initials.of("  __ ") == "?")
    }
}
