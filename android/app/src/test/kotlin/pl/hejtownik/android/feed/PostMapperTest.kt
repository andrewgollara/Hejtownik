package pl.hejtownik.android.feed

import pl.hejtownik.core.model.ContentLink
import pl.hejtownik.core.model.PostType
import pl.hejtownik.core.model.PostVideo
import pl.hejtownik.designsystem.component.MediaUi
import pl.hejtownik.designsystem.component.PostCardKind
import pl.hejtownik.designsystem.component.PostPriceUi
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PostMapperTest {

    private val warsaw = ZoneId.of("Europe/Warsaw")

    private fun map(post: pl.hejtownik.core.model.Post, revealed: Boolean = false) =
        post.toFeedItem(TestNow, warsaw, TestFeedStrings, revealed)



    @Test
    fun mapsTheFieldsEveryPostHas() {
        val item = map(
            testPost(
                slug = "ala-ma-kota",
                title = "Ala ma kota",
                excerpt = "Krótko o kocie",
                authorName = "kasia",
                tags = listOf("koty", "zwierzaki"),
                numLikes = 12,
                numComments = 5,
                isLiked = true,
            ),
        )
        assertEquals("ala-ma-kota", item.slug)
        val card = item.card
        assertEquals("Ala ma kota", card.title)
        assertEquals("Krótko o kocie", card.excerptMarkdown)
        assertEquals("kasia", card.authorName)
        assertEquals("Hydepark", card.communityName)
        assertEquals("2 godz. temu", card.timeLabel)
        assertEquals(listOf("koty", "zwierzaki"), card.tags)
        assertEquals(12, card.likeCount)
        assertEquals(true, card.liked)
        assertEquals(5, card.commentCount)
    }

    @Test
    fun aPostWithoutACommunityHasNoCommunityName() {
        assertNull(map(testPost(community = null)).card.communityName)
    }

    @Test
    fun theTitleHasItsHtmlEntitiesDecodedAndInvisibleCharactersRemoved() {

        assertEquals("Tom & Jerry – „test”", map(testPost(title = "Tom &amp; Jerry &#8211; &bdquo;test&rdquo;")).card.title)
        assertEquals("Tytuł", map(testPost(title = "${Char(0xFEFF)} Tytuł ${Char(0x200B)}")).card.title)
        assertEquals("&lt;", map(testPost(title = "&amp;lt;")).card.title, "decoded once, not twice")
    }



    @Test
    fun theExcerptIsPassedOnRawBecauseTheCardCleansItItself() {

        assertEquals("Tom &amp;amp; Jerry", map(testPost(excerpt = "Tom &amp;amp; Jerry")).card.excerptMarkdown)
    }

    @Test
    fun aBlankExcerptFallsBackToThePlainContent() {
        val card = map(testPost(excerpt = "  ", contentPlain = "Cała treść")).card
        assertEquals("Cała treść", card.excerptMarkdown)
    }

    @Test
    fun aLongExcerptIsClippedAtAWordWithAnEllipsis() {
        val card = map(testPost(excerpt = "słowo ".repeat(100))).card
        assertTrue(card.excerptMarkdown.length <= EXCERPT_MAX_CHARS + 1, "was ${card.excerptMarkdown.length}")
        assertTrue(card.excerptMarkdown.endsWith("słowo…"), card.excerptMarkdown.takeLast(20))
    }

    @Test
    fun clippingKeepsAShortTextAsItIs() {
        assertEquals("krótki", clipExcerpt("krótki", max = 10))
        assertEquals("1234567890", clipExcerpt("1234567890", max = 10))
    }

    @Test
    fun clippingNeverCutsAnHtmlEntityInHalf() {
        assertEquals("aaaaaaaa…", clipExcerpt("aaaaaaaa&amp;bbbbbbbb", max = 11))
        assertEquals("aaaaaaaa&amp;…", clipExcerpt("aaaaaaaa&amp;bbbbbbbb", max = 13))
    }

    @Test
    fun clippingNeverSplitsASurrogatePair() {
        val clipped = clipExcerpt("a".repeat(9) + "😀" + "b".repeat(20), max = 10)
        assertEquals("a".repeat(9) + "…", clipped)
    }

    @Test
    fun clippingPrefersAWordBoundaryOnlyWhenOneIsNear() {

        assertEquals("a".repeat(50) + "…", clipExcerpt("a".repeat(200), max = 50))
        assertEquals("Ala ma kota i…", clipExcerpt("Ala ma kota i psa oraz kanarka", max = 15))
    }



    private fun hidden(title: String, excerpt: String) = cardText(title, excerpt).also { assertEquals("", it.title, "title of: $title") }

    @Test
    fun aTitleThatIsTheWholeTextIsNotShownAndTheTextIsKept() {
        assertEquals("Tytuł", hidden("Tytuł", "  Tytuł \n").excerpt)
    }

    @Test
    fun aTitleThatStartsTheTextIsNotShownAndTheTrailingHashtagsLeaveTheText() {

        assertEquals("Jak sądzicie?", hidden("Jak sądzicie?", "Jak sądzicie? #hejto #glupiehejtozabawy #zalesie").excerpt)

        assertEquals(
            "Początek października #heheszki #ogrod #koty Lawenda kwitnie, kot się opala",
            hidden("Początek października #heheszki #ogrod", "Początek października #heheszki #ogrod #koty Lawenda kwitnie, kot się opala").excerpt,
        )
    }

    @Test
    fun aTitleThatContinuesAsTheTextIsNotShownAndNothingIsLost() {
        assertEquals("Tytuł\n\nDalszy ciąg", hidden("Tytuł", "Tytuł\n\nDalszy ciąg").excerpt)

        assertEquals("Kiedyś dowiesz się tak czuł się chlip", hidden("Kiedyś dowiesz się tak czu", "Kiedyś dowiesz się tak czuł się chlip").excerpt)
        assertEquals("Ala ma kota i psa", hidden("Ala ma kota…", "Ala ma kota i psa").excerpt)
        assertEquals("Ala ma kota i psa", hidden("Ala ma kota...", "Ala ma kota i psa").excerpt)
    }

    @Test
    fun aGeneratedTitleCutInsideAShortcodeIsStillRecognisedAsTheStartOfTheText() {
        val text = "Przyjemnie dziś 12.12.2026 27 liter w 3 słowach :large_green_circle::large_yellow_circle::white_circle: i dalej"
        hidden("Przyjemnie dziś 12.12.2026 27 liter w 3 słowach :large_green_circle...", text)
        hidden("Przyjemnie dziś 12.12.2026 27 liter w 3 słowach :large_green_ci...", text)
        assertEquals("Tytuł \uD83D\uDFE2...", cardText("Tytuł :large_green_circle...", "Zupełnie inny tekst").title)
    }

    @Test
    fun theHeadlineOfACardIsItsTitleOrTheStartOfItsTextWithEmojiInsteadOfShortcodes() {
        val text = ":zap: Ostatnie 7 dni :large_green_circle: i dalej"
        val hiddenTitle = map(testPost(title = "\u26A1 Ostatnie 7 dni \uD83D\uDFE2...", excerpt = text, content = text)).card
        assertEquals("", hiddenTitle.title)
        assertEquals("\u26A1 Ostatnie 7 dni \uD83D\uDFE2 i dalej", hiddenTitle.headline())
        val own = map(testPost(title = "Tytuł :zap:", excerpt = "Zupełnie inny tekst")).card
        assertEquals("Tytuł \u26A1", own.headline())
    }

    @Test
    fun aRealTitleIsShownOverItsExcerpt() {
        assertEquals(CardText("Tytuł", "Zupełnie inny tekst"), cardText("Tytuł", "Zupełnie inny tekst"))

        assertEquals("Ala", cardText("Ala", "Kot ma Alę").title)

        assertEquals("Kot", cardText("Kot", "Ala ma Kot").title)
    }

    @Test
    fun aBlankTitleShowsNoTitleAndTheWholeText() {
        assertEquals(CardText("", "Treść"), cardText("", "Treść"))
        assertEquals(CardText("", "Treść"), cardText("   ", "Treść"))
    }

    @Test
    fun aTitleWithNoTextAtAllStaysTheTitle() {
        assertEquals(CardText("Tytuł", ""), cardText("Tytuł", ""))
    }

    @Test
    fun aPostThatIsOnlyAHashtagKeepsTheHashtagAsItsText() {

        assertEquals(CardText("", "#smacznejkawusi"), cardText("#smacznejkawusi", "#smacznejkawusi"))
    }

    @Test
    fun aTextThatIsNothingButHashtagsKeepsAllOfThem() {

        assertEquals(CardText("", "#kawa #piwo"), cardText("#kawa #piwo", "#kawa #piwo"))
        assertEquals("#a #b #c", hidden("#a #b", "#a #b #c").excerpt)
        assertEquals("#a #b", hidden("#a", "#a #b").excerpt)
    }

    @Test
    fun aTextThatIsOnlyTheStartOfALongerTitleBecomesTheTextAndTheTitleIsNotShownTwice() {

        assertEquals(CardText("", "Ala ma kota i psa"), cardText("Ala ma kota i psa", "Ala ma kota"))

        assertEquals(CardText("Ala ma kota", "Ala ma psa"), cardText("Ala ma kota", "Ala ma psa"))
    }

    @Test
    fun rightToLeftTextsAreComparedLikeAnyOther() {
        val hebrew = "שלום עולם, מה שלומך היום"
        assertEquals(hebrew, hidden("שלום עולם", "$hebrew #tag").excerpt)
        val arabic = "مرحبا بالعالم"
        assertEquals("$arabic جميعا", hidden(arabic, "$arabic جميعا").excerpt)
        assertEquals("אחר", cardText("אחר", "שלום עולם").title)
    }

    @Test
    fun caseAndPolishDiacriticsAreComparedAsLetters() {
        assertEquals("ŁÓDŹ, ŻÓŁĆ i gęślą jaźń", hidden("Łódź, żółć", "ŁÓDŹ, ŻÓŁĆ i gęślą jaźń").excerpt)
        assertEquals("tytuł i dalej", hidden("Tytuł", "tytuł i dalej").excerpt, "a different case is the same title")

        val decomposed = java.text.Normalizer.normalize("zażółć gęślą jaźń", java.text.Normalizer.Form.NFD)
        assertEquals("zażółć gęślą jaźń i dalej", hidden(decomposed, "zażółć gęślą jaźń i dalej").excerpt)
        assertEquals("$decomposed i dalej", hidden("zażółć gęślą jaźń", "$decomposed i dalej").excerpt)

        assertEquals("lodz", cardText("lodz", "łódź").title)
    }

    @Test
    fun emojiAreComparedWhole() {
        assertEquals("Kawa ☕ i ciastko 🍰 w sobotę", hidden("Kawa ☕ i ciastko 🍰", "Kawa ☕ i ciastko 🍰 w sobotę").excerpt)

        val family = "👨‍👩‍👧"
        assertEquals("Rodzina $family", hidden("Rodzina $family", "Rodzina $family #rodzina").excerpt)

        assertEquals("Kocham ❤️ to", hidden("Kocham ❤ to", "Kocham ❤️ to").excerpt)

        assertEquals("Kawa ☕", cardText("Kawa ☕", "Kawa 🍰 i dalej").title)
    }

    @Test
    fun linksAreComparedByTheirVisibleText() {

        assertEquals(
            "Zobacz [hejto.pl](https://hejto.pl) teraz",
            hidden("Zobacz hejto.pl teraz", "Zobacz [hejto.pl](https://hejto.pl) teraz").excerpt,
        )
        assertEquals(
            "Patrz https://example.com/a?b=1 koniec",
            hidden("Patrz https://example.com/a?b=1", "Patrz https://example.com/a?b=1 koniec").excerpt,
        )

        assertEquals(
            "Dzięki [@kasia](/uzytkownik/kasia) za [\\#kotlin](https://www.hejto.pl/tag/kotlin)",
            hidden("Dzięki @kasia za #kotlin", "Dzięki [@kasia](/uzytkownik/kasia) za [\\#kotlin](https://www.hejto.pl/tag/kotlin)").excerpt,
        )

        assertEquals("To **ważne** sprawy", hidden("To ważne sprawy", "To **ważne** sprawy").excerpt)
    }

    @Test
    fun invisibleCharactersAndEntitiesDoNotHideADuplicate() {
        assertEquals("Tytuł", hidden("${Char(0xFEFF)}Tytuł", "Tytuł ${Char(0x200B)}#a").excerpt)

        assertEquals("Tom &amp; Jerry &amp; Co", hidden("Tom &amp; Jerry", "Tom &amp; Jerry &amp; Co").excerpt)
        assertEquals("Tom & Jerry i reszta", hidden("Tom &amp; Jerry", "Tom & Jerry i reszta").excerpt)
    }

    @Test
    fun lineBreaksInTheTitleDoNotHideThatTheTextRepeatsIt() {

        assertEquals(
            "Pomiar nr. 3301 Masa: 104.5kg Obwód: 103cm",
            hidden("Pomiar nr. 3301\nMasa: 104.5kg\nObwód: 103cm", "Pomiar nr. 3301 Masa: 104.5kg Obwód: 103cm #swiniobicie").excerpt,
        )
    }

    @Test
    fun aTitleWithRegexCharactersIsMatchedLiterally() {
        assertEquals("Cena (od 5+ zł)? [nowa] a.b", hidden("Cena (od 5+ zł)? [nowa] a.b", "Cena (od 5+ zł)? [nowa] a.b #okazje").excerpt)
        assertEquals("Cena (od 5+ zł)? [nowa] a.b", cardText("Cena (od 5+ zł)? [nowa] a.b", "Cena (od 5+ zł)? xyz").title)
    }

    @Test
    fun aHugeTextIsNeitherScannedWholeNorTakenForARepeatBeyondTheLimit() {

        val huge = "Tytuł " + "słowo ".repeat(500_000)
        val shown = cardText("Tytuł", huge)
        assertEquals("", shown.title)
        assertTrue(shown.excerpt.startsWith("Tytuł słowo słowo"))
        assertTrue(shown.excerpt.length <= EXCERPT_SCAN_LIMIT, "was ${shown.excerpt.length}")
        assertEquals("Tytuł", hidden("Tytuł", "Tytuł " + "#tag ".repeat(100)).excerpt)
    }

    @Test
    fun aPostWithHugePlainContentMapsToAShortExcerpt() {
        val card = map(testPost(excerpt = "", contentPlain = "słowo ".repeat(500_000))).card
        assertTrue(card.excerptMarkdown.length <= EXCERPT_MAX_CHARS + 1, "was ${card.excerptMarkdown.length}")
    }

    @Test
    fun theCardOfAPostWhoseTextStartsWithItsTitleHasNoTitle() {
        val duplicate = map(testPost(title = "Pierwsza linia", excerpt = "Pierwsza linia\n\nCiąg dalszy")).card
        assertEquals("", duplicate.title)
        assertEquals("Pierwsza linia\n\nCiąg dalszy", duplicate.excerptMarkdown)

        val real = map(testPost(title = "Prawdziwy tytuł", excerpt = "Treść wpisu")).card
        assertEquals("Prawdziwy tytuł", real.title)
        assertEquals("Treść wpisu", real.excerptMarkdown)

        val noExcerpt = map(testPost(title = "Sam tytuł", excerpt = "")).card
        assertEquals("Sam tytuł", noExcerpt.title)
        assertEquals("", noExcerpt.excerptMarkdown)
    }

    @Test
    fun theTitleIsCleanedBeforeItIsCompared() {
        assertEquals("", map(testPost(title = "Tom &amp; Jerry &#8211; test", excerpt = "Tom & Jerry – test i dalej")).card.title)
    }

    @Test
    fun aMaskedDiscussionDropsHejtosGeneratedTitleAndShowsNoExcerpt() {

        val card = map(testPost(title = "Pierwsza linia", excerpt = "Pierwsza linia i reszta", nsfw = true)).card
        assertEquals("", card.title)
        assertEquals("", card.excerptMarkdown)
    }

    @Test
    fun aMaskedDiscussionDropsItsTitleWhateverItMatches() {


        assertEquals("", map(testPost(title = "Mój tytuł", excerpt = "Zupełnie inny początek", nsfw = true)).card.title)
        assertEquals("", map(testPost(title = "Tytuł", excerpt = "", nsfw = true)).card.title)
        assertEquals("", map(testPost(title = "Tytuł", excerpt = "Tytuł", nsfw = true, type = PostType.Unknown)).card.title)
    }

    @Test
    fun aMaskedArticleLinkOrOfferKeepsItsOwnTitle() {
        for (type in listOf(PostType.Article, PostType.Link, PostType.Offer)) {
            val card = map(testPost(title = "Pierwsza linia", excerpt = "Pierwsza linia i reszta", type = type, nsfw = true)).card
            assertEquals("Pierwsza linia", card.title, "$type")
        }
    }

    @Test
    fun aMaskedCardOfEveryReasonDropsTheGeneratedTitle() {
        for (post in listOf(
            testPost(title = "Tekst", excerpt = "Tekst dalej", warContent = true),
            testPost(title = "Tekst", excerpt = "Tekst dalej", controversial = true),
            testPost(title = "Tekst", excerpt = "Tekst dalej", masked = true),
        )) {
            assertEquals("", map(post).card.title)
        }
    }

    @Test
    fun aRevealedPostIsMappedLikeAnOrdinaryOneWithTheGeneratedTitleLeftOutAndTheTextShown() {
        val revealed = testPost(title = "Pierwsza linia", excerpt = "Pierwsza linia i reszta", nsfw = true)
            .toFeedItem(TestNow, warsaw, TestFeedStrings, revealed = true).card
        assertEquals("", revealed.title)
        assertEquals("Pierwsza linia i reszta", revealed.excerptMarkdown)
    }



    @Test
    fun aPostAboveTheLocalLikeThresholdIsHot() {
        assertEquals(false, map(testPost(numLikes = HOT_LIKES - 1)).card.hot)
        assertEquals(true, map(testPost(numLikes = HOT_LIKES)).card.hot)
    }

    @Test
    fun everyPostOfARankedViewIsHot() {
        val ranked = testPost(numLikes = 0).toFeedItem(TestNow, warsaw, TestFeedStrings, rankedView = true)
        assertEquals(true, ranked.card.hot)
        assertEquals(false, testPost(numLikes = 0).toFeedItem(TestNow, warsaw, TestFeedStrings, rankedView = false).card.hot)
    }

    @Test
    fun theAuthorsRankAndItsValidatedColourArePassedOn() {
        val card = map(testPost(authorRank = "Autorytet", authorRankColor = "#2e7d32")).card
        assertEquals("Autorytet", card.authorRank)
        assertEquals(0x2E7D32, card.authorRankColorRgb)
    }

    @Test
    fun aRankColourThatIsNoSixDigitHexIsDroppedButTheRankNameStays() {
        val card = map(testPost(authorRank = "Autorytet", authorRankColor = "red")).card
        assertEquals("Autorytet", card.authorRank)
        assertNull(card.authorRankColorRgb)
        assertNull(map(testPost(authorRank = "  ", authorRankColor = "#2e7d32")).card.authorRank)
        assertNull(map(testPost()).card.authorRank)
    }



    @Test
    fun theFirstPictureIsTheLargeVariant() {
        val card = map(testPost(images = listOf(postImage("first"), postImage("second")))).card
        assertEquals("https://cdn.hejto.pl/uploads/posts/images/1200x900/first.jpg", card.imageUrl)
    }

    @Test
    fun aPictureOverPlainHttpIsDropped() {
        assertNull(map(testPost(images = listOf(postImage(scheme = "http")))).card.imageUrl)
    }

    @Test
    fun aPictureWithAnUnsafeSchemeIsDropped() {
        val unsafe = pl.hejtownik.core.model.ImageRef(urls = mapOf("1200x900" to "javascript:alert(1)"))
        assertNull(map(testPost(images = listOf(unsafe))).card.imageUrl)
        val file = pl.hejtownik.core.model.ImageRef(urls = mapOf("1200x900" to "file:///sdcard/x.jpg"))
        assertNull(map(testPost(images = listOf(file))).card.imageUrl)
    }

    @Test
    fun aVideoEntryIsSkippedForThePictureAfterIt() {
        val card = map(testPost(images = listOf(postImage("clip", type = "video"), postImage("still")))).card
        assertEquals("https://cdn.hejto.pl/uploads/posts/images/1200x900/still.jpg", card.imageUrl)
        assertNull(map(testPost(images = listOf(postImage("clip", type = "video")))).card.imageUrl)
    }

    @Test
    fun noImagesMeansNoPicture() {
        assertNull(map(testPost(images = emptyList())).card.imageUrl)
    }

    @Test
    fun theAvatarIsTheSmallEnoughVariantAndHttpsOnly() {
        assertEquals(
            "https://cdn.hejto.pl/uploads/users/images/avatars/250x250/u.jpg",
            map(testPost(authorAvatar = avatarImage())).card.authorAvatarUrl,
        )
        assertNull(map(testPost(authorAvatar = avatarImage(scheme = "http"))).card.authorAvatarUrl)
        assertNull(map(testPost(authorAvatar = null)).card.authorAvatarUrl)
    }



    @Test
    fun everyPostTypeHasAKindAndAnUnknownOneIsAPlainPost() {
        assertEquals(PostCardKind.Discussion, map(testPost(type = PostType.Discussion)).card.kind)
        assertEquals(PostCardKind.Article, map(testPost(type = PostType.Article)).card.kind)
        assertEquals(PostCardKind.Link, map(testPost(type = PostType.Link)).card.kind)
        assertEquals(PostCardKind.Offer, map(testPost(type = PostType.Offer)).card.kind)
        assertEquals(PostCardKind.Discussion, map(testPost(type = PostType.Unknown)).card.kind)
    }

    @Test
    fun aLinkPostShowsTheHostOfItsLinkWithoutWww() {
        val card = map(testPost(type = PostType.Link, link = "https://www.golero.pl/polska/nowe-ustalenia?x=1")).card
        assertEquals("golero.pl", card.linkHost)
    }

    @Test
    fun theHostRowIsHiddenOnlyWhenThePreviewIsThePostsOwnLink() {
        val own = map(testPost(type = PostType.Link, link = "https://youtu.be/3v7FA9Pztr4", contentLinks = listOf(ContentLink(url = "https://www.youtube.com/watch?v=3v7FA9Pztr4&feature=youtu.be")))).card
        assertTrue(own.linkIsPreviewed, "the preview is the post's link, spelled differently")
        val noPreview = map(testPost(type = PostType.Link, link = "https://golero.pl/a")).card
        assertFalse(noPreview.linkIsPreviewed)
        assertEquals("golero.pl", noPreview.linkHost)

        val other = map(
            testPost(
                type = PostType.Link,
                link = "https://golero.pl/a",
                contentLinks = listOf(ContentLink(url = "https://golero.pl/a"), ContentLink(url = "https://www.youtube.com/watch?v=dQw4w9WgXcQ", type = "video")),
            ),
        ).card
        assertEquals("golero.pl", other.linkHost)
    }

    @Test
    fun theHostIsLowerCasedAndLosesItsPort() {
        assertEquals("example.com", map(testPost(type = PostType.Link, link = "http://Example.COM:8080/x")).card.linkHost)
    }

    @Test
    fun aLinkPostFallsBackToItsFirstResolvedContentLink() {
        val previews = listOf(ContentLink(url = "https://golero.pl/a"), ContentLink(url = "https://other.example/b"))
        assertEquals("golero.pl", map(testPost(type = PostType.Link, link = null, contentLinks = previews)).card.linkHost)
    }

    @Test
    fun aLinkThatMayNotBeOpenedShowsNoHost() {
        assertNull(map(testPost(type = PostType.Link, link = "javascript:alert(1)")).card.linkHost)
        assertNull(map(testPost(type = PostType.Link, link = "https://good@evil.example/")).card.linkHost)
        assertNull(map(testPost(type = PostType.Link, link = null)).card.linkHost)

        val previews = listOf(ContentLink(url = "https://golero.pl/a"))
        assertEquals("golero.pl", map(testPost(type = PostType.Link, link = "javascript:alert(1)", contentLinks = previews)).card.linkHost)
    }

    @Test
    fun aLinkHostWithNonAsciiLettersIsShownAsPunycodeNeverAsLookAlikeLetters() {

        val host = assertNotNull(map(testPost(type = PostType.Link, link = "https://youtub${Char(0x0435)}.com/watch?v=dQw4w9WgXcQ")).card.linkHost)
        assertTrue(host.startsWith("xn--"), host)
        assertTrue(host.all { it.code < 128 }, host)
        assertTrue(host != "youtube.com")
    }

    @Test
    fun aLinkHostThatCannotBeWrittenInAsciiShowsNoHost() {
        assertNull(map(testPost(type = PostType.Link, link = "https://${"a".repeat(70)}${Char(0x0435)}.com/a")).card.linkHost)
    }

    @Test
    fun onlyLinkPostsShowAHost() {
        assertNull(map(testPost(type = PostType.Offer, link = "https://bit.ly/3A8PKfH")).card.linkHost)
        assertNull(map(testPost(type = PostType.Discussion, link = "https://golero.pl/a")).card.linkHost)
    }

    @Test
    fun anOfferShowsItsPricesAndCouponWithTheCurrency() {
        val card = map(testPost(type = PostType.Offer, regularPrice = "180", salePrice = "161", couponCode = "RABAT10")).card
        assertEquals(PostPriceUi(sale = "161 zł", regular = "180 zł", coupon = "RABAT10"), card.price)
    }

    @Test
    fun aPriceThatAlreadyCarriesACurrencyIsLeftAlone() {
        val card = map(testPost(type = PostType.Offer, regularPrice = "\$39.86", salePrice = "36,86 zł")).card
        assertEquals(PostPriceUi(sale = "36,86 zł", regular = "\$39.86", coupon = null), card.price)
    }

    @Test
    fun numbersWithSeparatorsGetTheCurrencyToo() {
        assertEquals("1 299,99 zł", map(testPost(type = PostType.Offer, salePrice = "1 299,99")).card.price?.sale)
        assertEquals("161.50 zł", map(testPost(type = PostType.Offer, salePrice = "161.50")).card.price?.sale)
    }

    @Test
    fun theUsualPriceIsDroppedWhenItEqualsTheSalePrice() {
        val card = map(testPost(type = PostType.Offer, regularPrice = "161", salePrice = "161")).card
        assertEquals(PostPriceUi(sale = "161 zł", regular = null, coupon = null), card.price)
    }

    @Test
    fun anOfferWithOnlyACouponStillShowsIt() {
        assertEquals(PostPriceUi(null, null, "KOD"), map(testPost(type = PostType.Offer, couponCode = " KOD ")).card.price)
    }

    @Test
    fun anOfferWithNothingToShowHasNoPriceBlock() {
        assertNull(map(testPost(type = PostType.Offer, regularPrice = " ", salePrice = "", couponCode = null)).card.price)
    }

    @Test
    fun onlyOffersShowPrices() {
        assertNull(map(testPost(type = PostType.Discussion, regularPrice = "180", salePrice = "161")).card.price)
    }



    @Test
    fun anOrdinaryPostIsNotMasked() {
        assertNull(map(testPost()).card.maskReason)
    }

    @Test
    fun eachSensitiveFlagMasksWithItsReason() {
        assertEquals("Treści 18+", map(testPost(nsfw = true)).card.maskReason)
        assertEquals("Treści o wojnie", map(testPost(warContent = true)).card.maskReason)
        assertEquals("Treści kontrowersyjne", map(testPost(controversial = true)).card.maskReason)
        assertEquals("Treść ukryta", map(testPost(masked = true)).card.maskReason)
    }

    @Test
    fun theMostSpecificReasonWinsWhenSeveralFlagsAreSet() {
        assertEquals("Treści 18+", map(testPost(nsfw = true, warContent = true, controversial = true, masked = true)).card.maskReason)
        assertEquals("Treści o wojnie", map(testPost(warContent = true, controversial = true, masked = true)).card.maskReason)
        assertEquals("Treści kontrowersyjne", map(testPost(controversial = true, masked = true)).card.maskReason)
    }

    @Test
    fun explicitLanguageAloneDoesNotMask() {
        val post = testPost().copy(explicitLanguage = true)
        assertNull(map(post).card.maskReason)
    }

    @Test
    fun aMaskedCardCarriesNeitherTheExcerptNorThePicture() {

        val card = map(testPost(nsfw = true, excerpt = "wrażliwa treść", images = listOf(postImage()))).card
        assertEquals("", card.excerptMarkdown)
        assertNull(card.imageUrl)
        assertEquals("", card.title)
    }

    @Test
    fun aMaskedLinkPostHidesItsHostAndAMaskedOfferItsPrice() {

        val link = map(testPost(type = PostType.Link, link = "https://www.golero.pl/x", nsfw = true)).card
        assertNull(link.linkHost)
        val offer = map(testPost(type = PostType.Offer, salePrice = "161", couponCode = "KOD", controversial = true)).card
        assertNull(offer.price)
        assertEquals("golero.pl", map(testPost(type = PostType.Link, link = "https://www.golero.pl/x", nsfw = true), revealed = true).card.linkHost)
        assertEquals(PostPriceUi("161 zł", null, "KOD"), map(testPost(type = PostType.Offer, salePrice = "161", couponCode = "KOD", controversial = true), revealed = true).card.price)
    }

    @Test
    fun aRevealedPostIsShownInFull() {
        val card = map(testPost(nsfw = true, excerpt = "wrażliwa treść", images = listOf(postImage())), revealed = true).card
        assertNull(card.maskReason)
        assertEquals("wrażliwa treść", card.excerptMarkdown)
        assertEquals("https://cdn.hejto.pl/uploads/posts/images/1200x900/a.jpg", card.imageUrl)
    }



    private val uploaded = PostVideo(
        urls = mapOf("1080p" to "https://cdn.hejto.pl/uploads/posts/videos/1080p/a.mp4", "thumbnail" to "https://cdn.hejto.pl/uploads/posts/videos/thumbnail/a.jpg"),
        type = "video",
        uuid = "u-1",
    )

    @Test
    fun aCardCarriesTheVideoOfItsPost() {
        val media = map(testPost(video = uploaded)).card.media.single()
        assertEquals("https://cdn.hejto.pl/uploads/posts/videos/1080p/a.mp4", (media as MediaUi.UploadedVideo).videoUrl)
    }

    @Test
    fun aCardCarriesOnePreviewOfTheLinksOfItsPost() {
        val links = listOf(ContentLink(url = "https://golero.pl/a", title = "A"), ContentLink(url = "https://www.youtube.com/watch?v=abc", title = "B"))
        val media = map(testPost(contentLinks = links)).card.media.single() as MediaUi.LinkPreview
        assertEquals("B", media.title, "the link to a video wins over the first link")
    }

    @Test
    fun aLinkPostKeepsItsHostAndGainsAPreview() {
        val card = map(testPost(type = PostType.Link, link = "https://golero.pl/a", contentLinks = listOf(ContentLink(url = "https://golero.pl/a", title = "A")))).card
        assertEquals("golero.pl", card.linkHost)
        assertEquals(1, card.media.size)
    }

    @Test
    fun aLinkPostAsHejtoSendsItIsALinkCardWithItsPictureDrawnOnce() {


        val picture = pl.hejtownik.core.model.ImageRef(urls = mapOf("1200x900" to "https://cdn.hejto.pl/uploads/posts/images/1200x900/a.jpg"))
        val preview = ContentLink(
            url = "https://weszlo.com/mazurek/",
            title = "Mazurek skrytykowany",
            site = "weszlo.com",
            images = listOf(pl.hejtownik.core.model.LinkImage(url = "https://static.weszlo.com/a.jpg")),
        )
        val card = map(testPost(type = PostType.Link, link = "https://weszlo.com/mazurek/", images = listOf(picture), contentLinks = listOf(preview))).card
        assertEquals(PostCardKind.Link, card.kind, "the card is labelled Znalezisko from this")
        assertEquals("https://cdn.hejto.pl/uploads/posts/images/1200x900/a.jpg", card.imageUrl)
        val media = card.media.single() as MediaUi.LinkPreview
        assertEquals("weszlo.com", media.host)
        assertNull(media.imageUrl, "the post's own picture is not drawn a second time in the preview")
        assertNull(media.otherSiteImageUrl)
    }

    @Test
    fun aLinkPostWithNoResolvedPreviewStillShowsWhereItLeads() {
        val card = map(testPost(type = PostType.Link, link = "https://weszlo.com/mazurek/", contentLinks = emptyList())).card
        assertEquals(PostCardKind.Link, card.kind)
        assertEquals(emptyList(), card.media)
        assertEquals("weszlo.com", card.linkHost, "the card falls back to the host row")
    }

    @Test
    fun aMaskedCardCarriesNoMediaUntilItIsRevealed() {
        val post = testPost(nsfw = true, video = uploaded, contentLinks = listOf(ContentLink(url = "https://golero.pl/a", title = "A")))
        assertEquals(emptyList(), map(post).card.media, "a video or a link picture would give the post away")
        assertEquals(1, map(post, revealed = true).card.media.size)
    }
}
