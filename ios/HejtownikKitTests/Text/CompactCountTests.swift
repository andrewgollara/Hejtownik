import Testing
@testable import HejtownikKit

struct CompactCountTests {
    @Test func belowAThousandIsVerbatim() {
        #expect(CompactCount.format(0) == "0")
        #expect(CompactCount.format(7) == "7")
        #expect(CompactCount.format(999) == "999")
    }

    @Test func thousandsUseTysWithOneTruncatedDecimalBelowTen() {
        #expect(CompactCount.format(1_000) == "1 tys.")
        #expect(CompactCount.format(1_050) == "1 tys.")
        #expect(CompactCount.format(1_500) == "1,5 tys.")
        #expect(CompactCount.format(1_999) == "1,9 tys.")
        #expect(CompactCount.format(9_999) == "9,9 tys.")
        #expect(CompactCount.format(10_000) == "10 tys.")
        #expect(CompactCount.format(123_456) == "123 tys.")
        #expect(CompactCount.format(999_999) == "999 tys.")
    }

    @Test func millionsUseMln() {
        #expect(CompactCount.format(1_000_000) == "1 mln")
        #expect(CompactCount.format(2_500_000) == "2,5 mln")
        #expect(CompactCount.format(12_000_000) == "12 mln")
    }

    @Test func negativeKeepsTheSign() {
        #expect(CompactCount.format(-3) == "-3")
        #expect(CompactCount.format(-1_200) == "-1,2 tys.")
    }
}
