package pl.hejtownik.designsystem.markdown

import kotlin.test.Test
import kotlin.test.assertEquals

class HejtoLinkTest {

    @Test
    fun relativeMentionAsHejtoWritesIt() {

        assertEquals(HejtoLink.Mention("kasia"), classifyHejtoLink("/uzytkownik/kasia"))
        assertEquals(HejtoLink.Mention("kasia"), classifyHejtoLink("/uzytkownik/kasia/"))
    }

    @Test
    fun absoluteMentionIgnoresQueryAndFragment() {
        assertEquals(HejtoLink.Mention("kasia"), classifyHejtoLink("https://www.hejto.pl/uzytkownik/kasia?ref=app#top"))
    }

    @Test
    fun hashtagAsHejtoWritesIt() {

        assertEquals(HejtoLink.Tag("programowanie"), classifyHejtoLink("https://www.hejto.pl/tag/programowanie"))
    }

    @Test
    fun relativeHashtag() {
        assertEquals(HejtoLink.Tag("kotlin"), classifyHejtoLink("/tag/kotlin"))
        assertEquals(HejtoLink.Tag("kotlin"), classifyHejtoLink("/tag/kotlin/"))
    }

    @Test
    fun tagIgnoresQueryAndFragment() {
        assertEquals(HejtoLink.Tag("kotlin"), classifyHejtoLink("https://www.hejto.pl/tag/kotlin?sort=new#top"))
        assertEquals(HejtoLink.Tag("kotlin"), classifyHejtoLink("/tag/kotlin?sort=new"))
    }

    @Test
    fun hostWithoutWwwAndPercentEncodedPolishTag() {
        assertEquals(HejtoLink.Tag("świąteczne"), classifyHejtoLink("https://hejto.pl/tag/%C5%9Bwi%C4%85teczne/"))
    }

    @Test
    fun percentEncodedPolishMention() {
        assertEquals(HejtoLink.Mention("łucja"), classifyHejtoLink("/uzytkownik/%C5%82ucja"))
    }

    @Test
    fun plainHttpAndUpperCaseHostAreStillHejto() {
        assertEquals(HejtoLink.Tag("kotlin"), classifyHejtoLink("http://HEJTO.PL/tag/kotlin"))
        assertEquals(HejtoLink.Mention("kasia"), classifyHejtoLink("HTTPS://www.Hejto.pl/uzytkownik/kasia"))
    }

    @Test
    fun plusInASegmentIsALiteralPlus() {
        assertEquals(HejtoLink.Tag("c++"), classifyHejtoLink("/tag/c++"))
    }

    @Test
    fun malformedPercentEscapeFallsBackToTheRawSegmentInsteadOfThrowing() {
        assertEquals(HejtoLink.Tag("100%"), classifyHejtoLink("/tag/100%"))
    }

    @Test
    fun otherHejtoPathsAreExternalAndAbsolute() {
        assertEquals(HejtoLink.External("https://www.hejto.pl/tag/x/y"), classifyHejtoLink("https://www.hejto.pl/tag/x/y"))
        assertEquals(HejtoLink.External("https://www.hejto.pl"), classifyHejtoLink("https://www.hejto.pl"))
    }

    @Test
    fun emptyUsernameIsNotAMention() {
        assertEquals(HejtoLink.External("https://www.hejto.pl/uzytkownik/"), classifyHejtoLink("/uzytkownik/"))
    }

    @Test
    fun foreignHostsAreExternalEvenWithHejtoLookingPaths() {
        assertEquals(HejtoLink.External("https://example.com/tag/x"), classifyHejtoLink("https://example.com/tag/x"))
        assertEquals(HejtoLink.External("https://nothejto.pl/uzytkownik/x"), classifyHejtoLink("https://nothejto.pl/uzytkownik/x"))
        assertEquals(HejtoLink.External("mailto:ktos@example.com"), classifyHejtoLink("mailto:ktos@example.com"))
    }

    @Test
    fun protocolRelativeLinksResolveToHttpsInsteadOfStayingOnHejto() {
        assertEquals(HejtoLink.Tag("kotlin"), classifyHejtoLink("//www.hejto.pl/tag/kotlin"))
        assertEquals(HejtoLink.External("https://example.com/a?b=c"), classifyHejtoLink("//example.com/a?b=c"))
    }

    @Test
    fun relativeLinksWithoutALeadingSlashResolveAgainstTheSiteRoot() {
        assertEquals(HejtoLink.Mention("kasia"), classifyHejtoLink("uzytkownik/kasia"))
        assertEquals(HejtoLink.Tag("kotlin"), classifyHejtoLink("tag/kotlin"))
        assertEquals(HejtoLink.Post("abc"), classifyHejtoLink("wpis/abc"))
    }

    @Test
    fun externalUrlsKeepTheirQueryAndFragment() {
        assertEquals(HejtoLink.External("https://example.com/a?b=c#d"), classifyHejtoLink("https://example.com/a?b=c#d"))
    }

    @Test
    fun surroundingWhitespaceIsTrimmed() {
        assertEquals(HejtoLink.Tag("kotlin"), classifyHejtoLink("  https://www.hejto.pl/tag/kotlin  "))
    }

    @Test
    fun relativePostPathIsAPost() {
        assertEquals(HejtoLink.Post("abc"), classifyHejtoLink("/wpis/abc"))
        assertEquals(HejtoLink.Post("abc"), classifyHejtoLink("/wpis/abc/"))
    }

    @Test
    fun absolutePostUrlIgnoresQueryAndFragmentAndAcceptsEveryHejtoHostSpelling() {
        assertEquals(HejtoLink.Post("abc-123"), classifyHejtoLink("https://www.hejto.pl/wpis/abc-123?ref=app#komentarze"))
        assertEquals(HejtoLink.Post("abc"), classifyHejtoLink("http://HEJTO.PL/wpis/abc"))
        assertEquals(HejtoLink.Post("abc"), classifyHejtoLink("//www.hejto.pl/wpis/abc"))
        assertEquals(HejtoLink.Post("abc"), classifyHejtoLink("  https://hejto.pl/wpis/abc  "))
    }

    @Test
    fun percentEscapesInAPostSlugAreDecoded() {
        assertEquals(HejtoLink.Post("zażółć"), classifyHejtoLink("/wpis/za%C5%BC%C3%B3%C5%82%C4%87"))
        assertEquals(HejtoLink.Post("ala-ma"), classifyHejtoLink("/wpis/ala%2Dma"))
    }

    @Test
    fun aSlugKeepsLettersDigitsAndTheUnreservedMarks() {
        for (slug in listOf("ala-ma-kota", "Ala_ma.kota~2", "a1b2c3", "kiedys-dowiesz-sie-ze-slowa-bola-chlop-chlip-i-zobaczysz-jak-to-jest-sie-tak-czu", "a.b", "...a", "a..b")) {
            assertEquals(HejtoLink.Post(slug), classifyHejtoLink("/wpis/$slug"), slug)
        }
    }

    @Test
    fun aSlugOutsideThatCharacterSetStaysExternal() {

        for (junk in listOf("/wpis/a+b", "/wpis/100%", "/wpis/a%25b", "/wpis/%252F", "/wpis/a%3Fb", "/wpis/a%23b", "/wpis/a%5Cb", "/wpis/a%3Cb", "/wpis/a%40b", "/wpis/a%27b", "/wpis/a,b", "/wpis/a;b", "/wpis/a:b", "/wpis/a%E2%80%8Bb")) {
            assertEquals(HejtoLink.External("https://www.hejto.pl$junk"), classifyHejtoLink(junk), junk)
        }
    }

    @Test
    fun dotSegmentsAreNotSlugs() {

        for (junk in listOf("/wpis/.", "/wpis/..", "/wpis/%2e", "/wpis/%2E%2E", "/wpis/.%2e")) {
            assertEquals(HejtoLink.External("https://www.hejto.pl$junk"), classifyHejtoLink(junk), junk)
        }
    }

    @Test
    fun junkAfterWpisStaysExternal() {
        for (junk in listOf("/wpis/", "/wpis", "/wpis/a/b", "/wpis/a/komentarze", "/wpis//", "/wpisy/abc")) {
            assertEquals(HejtoLink.External("https://www.hejto.pl$junk"), classifyHejtoLink(junk), junk)
        }
    }

    @Test
    fun aSlugThatDecodesToSomethingUnsafeStaysExternal() {

        for (junk in listOf("/wpis/%2F", "/wpis/a%2Fb", "/wpis/%00", "/wpis/a%0Ab", "/wpis/%20", "/wpis/a%20b")) {
            assertEquals(HejtoLink.External("https://www.hejto.pl$junk"), classifyHejtoLink(junk), junk)
        }
    }

    @Test
    fun aPostPathOnAForeignHostIsExternal() {
        assertEquals(HejtoLink.External("https://example.com/wpis/abc"), classifyHejtoLink("https://example.com/wpis/abc"))
        assertEquals(HejtoLink.External("https://nothejto.pl/wpis/abc"), classifyHejtoLink("https://nothejto.pl/wpis/abc"))
    }

    @Test
    fun mentionsAndTagsWithUnderscoresKeepTheWholeName() {
        assertEquals(HejtoLink.Mention("Rybka_z_mordom_jenota"), classifyHejtoLink("/uzytkownik/Rybka_z_mordom_jenota"))
        assertEquals(HejtoLink.Mention("_lead"), classifyHejtoLink("https://www.hejto.pl/uzytkownik/_lead"))
        assertEquals(HejtoLink.Mention("a_1-b.c"), classifyHejtoLink("/uzytkownik/a_1-b.c"))
        assertEquals(HejtoLink.Tag("kot_pies"), classifyHejtoLink("https://www.hejto.pl/tag/kot_pies"))
    }
}
