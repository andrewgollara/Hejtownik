import Testing
@testable import HejtownikKit

struct TextCleanupTests {
    @Test func decodesNamedAndNumericEntitiesOnce() {
        #expect(TextCleanup.decodeBasicHTMLEntities("Tom &amp; Jerry &#8211; &bdquo;test&rdquo;") == "Tom & Jerry – „test”")
        #expect(TextCleanup.decodeBasicHTMLEntities("&amp;lt;") == "&lt;", "decoded once, not twice")
        #expect(TextCleanup.decodeBasicHTMLEntities("&#x1F600;") == "😀")
        #expect(TextCleanup.decodeBasicHTMLEntities("a &lt; b &gt; c &quot;d&quot; &apos;e&apos;") == "a < b > c \"d\" 'e'")
    }

    @Test func leavesWhatItDoesNotKnowAsWritten() {
        #expect(TextCleanup.decodeBasicHTMLEntities("&foo; & bar &#; &#xZZ; &amp") == "&foo; & bar &#; &#xZZ; &amp")
        #expect(TextCleanup.decodeBasicHTMLEntities("&#55357;") == "&#55357;", "a surrogate is not a character")
        #expect(TextCleanup.decodeBasicHTMLEntities("&#0;") == "&#0;")
        #expect(TextCleanup.decodeBasicHTMLEntities("bez encji") == "bez encji")
    }

    @Test func stripsOnlyTheInvisibleCharactersThatCarryNoMeaning() {
        #expect(TextCleanup.stripInvisibleChars("\u{FEFF} Tytuł \u{200B}x\u{2060}") == " Tytuł x")
        #expect(TextCleanup.stripInvisibleChars("👨\u{200D}👩\u{200D}👧") == "👨\u{200D}👩\u{200D}👧", "the joiner stays: it glues emoji")
    }

    @Test func cleanExcerptDoesBoth() {
        #expect(TextCleanup.cleanExcerpt("\u{FEFF}Tom &amp; Jerry") == "Tom & Jerry")
    }
}
