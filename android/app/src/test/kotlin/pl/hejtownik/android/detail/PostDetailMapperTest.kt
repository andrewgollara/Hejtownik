package pl.hejtownik.android.detail

import pl.hejtownik.android.feed.TestFeedStrings
import pl.hejtownik.android.feed.TestNow
import pl.hejtownik.android.feed.avatarImage
import pl.hejtownik.android.feed.postImage
import pl.hejtownik.android.feed.testPost
import pl.hejtownik.core.model.ContentLink
import pl.hejtownik.core.model.LinkImage
import pl.hejtownik.core.model.Post
import pl.hejtownik.core.model.PostType
import pl.hejtownik.core.model.PostVideo
import pl.hejtownik.designsystem.component.MediaUi
import pl.hejtownik.designsystem.component.PostCardKind
import pl.hejtownik.designsystem.component.PostPriceUi
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PostDetailMapperTest {

    private val warsaw = ZoneId.of("Europe/Warsaw")

    private fun map(post: Post, revealed: Boolean = false) = post.toPostDetailUi(TestNow, warsaw, TestFeedStrings, revealed)

    @Test
    fun aLinkPostWhoseLinkIsSpelledDifferentlyInItsPreviewIsMarkedAsPreviewedSoThereIsOneCard() {

        val spelled = testPost(
            type = PostType.Link,
            link = "https://youtu.be/3v7FA9Pztr4",
            contentLinks = listOf(preview("https://www.youtube.com/watch?v=3v7FA9Pztr4&feature=youtu.be")),
        )
        assertTrue(map(spelled).linkIsPreviewed)
        assertTrue(map(spelled.copy(link = "https://www.youtube.com/watch?v=3v7FA9Pztr4&feature=youtu.be")).linkIsPreviewed, "the same spelling too")
        val withoutPreview = testPost(type = PostType.Link, link = "https://golero.pl/a")
        assertFalse(map(withoutPreview).linkIsPreviewed)
        val otherLinkOnly = testPost(type = PostType.Link, link = "https://golero.pl/a", contentLinks = listOf(preview("https://golero.pl/a"), preview("https://other.example/b")))
        assertTrue(map(otherLinkOnly).linkIsPreviewed)
        assertFalse(map(testPost(type = PostType.Discussion, contentLinks = listOf(preview("https://golero.pl/a")))).linkIsPreviewed, "only a link post has an own link")
    }

    @Test
    fun theAuthorsRankAndItsValidatedColourArePassedOn() {
        val ui = map(testPost(authorRank = "Autorytet", authorRankColor = "#2e7d32"))
        assertEquals("Autorytet", ui.authorRank)
        assertEquals(0x2E7D32, ui.authorRankColorRgb)
        val bad = map(testPost(authorRank = "Autorytet", authorRankColor = "javascript:1"))
        assertEquals("Autorytet", bad.authorRank)
        assertNull(bad.authorRankColorRgb)
        assertNull(map(testPost(authorRank = "  ", authorRankColor = "#2e7d32")).authorRank)
        assertNull(map(testPost(authorRank = "  ", authorRankColor = "#2e7d32")).authorRankColorRgb)
    }

    @Test
    fun aMaskedPostStillNamesItsAuthorWithTheRank() {
        val ui = map(testPost(authorRank = "Autorytet", authorRankColor = "#2e7d32", nsfw = true))
        assertEquals("Autorytet", ui.authorRank)
    }



    @Test
    fun mapsTheFieldsEveryPostHas() {
        val ui = map(
            testPost(
                title = "Ala ma kota",
                content = "Cała treść posta",
                authorName = "kasia",
                authorAvatar = avatarImage("k"),
                tags = listOf("koty", "zwierzaki"),
                numLikes = 12,
                numComments = 5,
                isLiked = true,
            ),
        )
        assertEquals("Ala ma kota", ui.title)
        assertEquals("Cała treść posta", ui.contentMarkdown)
        assertEquals("kasia", ui.authorName)
        assertEquals("https://cdn.hejto.pl/uploads/users/images/avatars/250x250/k.jpg", ui.authorAvatarUrl)
        assertEquals("Hydepark", ui.communityName)
        assertEquals("2 godz. temu", ui.timeLabel)
        assertEquals(listOf("koty", "zwierzaki"), ui.tags)
        assertEquals(12, ui.likeCount)
        assertTrue(ui.liked)
        assertEquals(5, ui.commentCount)
        assertEquals(PostCardKind.Discussion, ui.kind)
        assertNull(ui.maskReason)
        assertNull(ui.link)
        assertNull(ui.offer)
    }

    @Test
    fun theWholeBodyIsKeptAndNotClippedLikeAnExcerpt() {
        val long = (1..400).joinToString("\n\n") { "Akapit $it z treścią artykułu." }
        assertEquals(long, map(testPost(type = PostType.Article, content = long)).contentMarkdown)
        assertEquals(PostCardKind.Article, map(testPost(type = PostType.Article)).kind)
    }

    @Test
    fun titleAndBodyHaveEntitiesDecodedOnceAndInvisibleCharactersRemoved() {
        val ui = map(testPost(title = "Tom &amp; Jerry", content = "${Char(0xFEFF)}„cytat&quot; i &amp;lt;${Char(0x200B)}"))
        assertEquals("Tom & Jerry", ui.title)
        assertEquals("„cytat\" i &lt;", ui.contentMarkdown)
    }

    @Test
    fun markdownIsLeftAlone() {
        val body = "**pogrubienie** [@kasia](/uzytkownik/kasia) [\\#kotlin](https://www.hejto.pl/tag/kotlin) \\(nawias\\)"
        assertEquals(body, map(testPost(content = body)).contentMarkdown)
    }

    @Test
    fun aPostWithoutACommunityOrAvatarHasNeither() {
        val ui = map(testPost(community = null, authorAvatar = null))
        assertNull(ui.communityName)
        assertNull(ui.authorAvatarUrl)
    }

    @Test
    fun aPlainHttpAvatarIsDropped() {
        assertNull(map(testPost(authorAvatar = avatarImage("k", scheme = "http"))).authorAvatarUrl)
    }

    @Test
    fun theSwitchesForLikesAndCommentsAreCarriedOver() {
        val off = map(testPost(commentsEnabled = false, likesEnabled = false))
        assertFalse(off.commentsEnabled)
        assertFalse(off.likesEnabled)
        val on = map(testPost())
        assertTrue(on.commentsEnabled && on.likesEnabled)
    }



    @Test
    fun aDiscussionTitleThatIsOnlyTheStartOfItsTextIsLeftOut() {

        val ui = map(testPost(type = PostType.Discussion, title = "Ala ma kota i psa", excerpt = "Ala ma kota i psa oraz chomika, który mieszka w klatce.", content = "Ala ma kota i psa oraz chomika, który mieszka w klatce."))
        assertEquals("", ui.title)
        assertEquals("Ala ma kota i psa oraz chomika, który mieszka w klatce.", ui.contentMarkdown, "the text itself is shown whole")
    }

    @Test
    fun aGeneratedTitleCutInsideAShortcodeShowsTheEmojiLikeTheBody() {
        val text = "Przyjemnie dziś 12.12.2026 - flag #diffle #difflepl 27 liter w 3 słowach :large_green_circle::large_yellow_circle::white_circle: i dalej"
        val ui = map(
            testPost(
                type = PostType.Discussion,
                title = "Przyjemnie dziś 12.12.2026 - flag #diffle #difflepl 27 liter w 3 słowach :large_green_circle...",
                excerpt = text,
                content = text,
            ),
        )
        assertEquals("Przyjemnie dziś 12.12.2026 - flag #diffle #difflepl 27 liter w 3 słowach \uD83D\uDFE2...", ui.title)
        assertTrue("\uD83D\uDFE2\uD83D\uDFE1\u26AA" in ui.contentMarkdown)
    }

    @Test
    fun theTitleMayEndAtPunctuationOrWhereTheTextEndsToo() {
        assertEquals("", map(testPost(title = "Cześć wszystkim", excerpt = "Cześć wszystkim, jak się macie?")).title)
        assertEquals("", map(testPost(title = "Cześć wszystkim", excerpt = "Cześć wszystkim")).title)
    }

    @Test
    fun lineBreaksAndRepeatedBlanksDoNotHideThatTheTitleIsTheStart() {
        assertEquals("", map(testPost(title = "Pierwsza linia\ndruga linia", excerpt = "Pierwsza linia druga linia i dalej")).title)
    }

    @Test
    fun theFullTextIsUsedWhenThereIsNoExcerpt() {
        assertEquals("", map(testPost(title = "Ala ma kota", excerpt = "", contentPlain = "Ala ma kota i psa")).title)
    }

    @Test
    fun aTitleThatIsNotTheStartOfTheTextStays() {
        assertEquals("Prawdziwy tytuł", map(testPost(title = "Prawdziwy tytuł", excerpt = "Zupełnie inny początek tekstu")).title)
        assertEquals("Ala", map(testPost(title = "Ala", excerpt = "Zaczyna się inaczej. Ala")).title)
    }

    @Test
    fun aTitleCutInTheMiddleOfAWordStays() {
        assertEquals("Ala ma ko", map(testPost(title = "Ala ma ko", excerpt = "Ala ma kota")).title)
    }

    @Test
    fun aTitleWithRegexCharactersIsMatchedLiterally() {
        assertEquals("", map(testPost(title = "Czy (to) działa? [tak]", excerpt = "Czy (to) działa? [tak] bo tak")).title)
        assertEquals("Czy .* działa", map(testPost(title = "Czy .* działa", excerpt = "Czy to działa")).title)
    }

    @Test
    fun articlesLinksAndOffersAlwaysKeepTheirTitles() {
        for (type in listOf(PostType.Article, PostType.Link, PostType.Offer)) {
            assertEquals("Tytuł", map(testPost(type = type, title = "Tytuł", excerpt = "Tytuł i dalszy ciąg")).title, "$type")
        }
    }

    @Test
    fun aHugeTextIsNotScannedWhole() {

        val article = "Tytuł " + "słowo ".repeat(1_000_000)
        assertEquals("", map(testPost(title = "Tytuł", excerpt = "", contentPlain = article)).title)
    }



    @Test
    fun tagsAlreadyWrittenInTheTextAreNotRepeatedAsLabels() {
        val ui = map(testPost(tags = listOf("kotlin", "android", "compose"), content = "Tekst [\\#kotlin](https://www.hejto.pl/tag/kotlin) i #Android też"))
        assertEquals(listOf("compose"), ui.tags)
    }

    @Test
    fun aTagThatIsOnlyPartOfALongerHashtagIsStillShown() {
        assertEquals(listOf("kotlin"), map(testPost(tags = listOf("kotlin"), content = "#kotlinx i x#kotlin")).tags)
    }

    @Test
    fun withoutTagsInTheTextEveryTagIsShown() {
        assertEquals(listOf("a", "b"), map(testPost(tags = listOf("a", "b"), content = "Zwykły tekst")).tags)
    }

    @Test
    fun aMaskedPostShowsAllItsTagsBecauseItsTextIsHidden() {
        assertEquals(listOf("kotlin", "android"), map(testPost(nsfw = true, tags = listOf("kotlin", "android"), content = "#kotlin #android")).tags)
    }

    @Test
    fun aTagWithRegexCharactersIsMatchedLiterally() {
        assertEquals(listOf("c++"), map(testPost(tags = listOf("c++"), content = "#cc")).tags)
    }



    @Test
    fun picturesKeepTheirOrderWithTheSizeTheFeedCardLoadedAndTheLargestOneForALookCloser() {
        val ui = map(testPost(images = listOf(postImage("a"), postImage("b"), postImage("c"))))
        assertEquals(3, ui.images.size)
        assertEquals(listOf("a", "b", "c"), ui.images.map { it.url.substringAfterLast('/').substringBefore('.') })

        assertEquals("https://cdn.hejto.pl/uploads/posts/images/1200x900/a.jpg", ui.images[0].url)
        assertEquals("https://cdn.hejto.pl/uploads/posts/images/1200x900/a.jpg", ui.images[0].fullUrl)
    }

    @Test
    fun picturesOverPlainHttpOrWithAnUnsafeSchemeAreDropped() {
        val ui = map(testPost(images = listOf(postImage("a", scheme = "http"), postImage("b", scheme = "javascript"), postImage("c"))))
        assertEquals(1, ui.images.size)
        assertTrue(ui.images.single().url.endsWith("/c.jpg"))
    }

    @Test
    fun videoEntriesAreNotPictures() {
        val ui = map(testPost(images = listOf(postImage("v", type = "video"), postImage("a"))))
        assertEquals(1, ui.images.size)
        assertTrue(ui.images.single().url.endsWith("/a.jpg"))
    }



    private fun preview(url: String, title: String? = "Tytuł strony", favicon: String? = "https://www.youtube.com/favicon.ico") = ContentLink(
        url = url,
        site = "golero.pl",
        title = title,
        favicon = favicon?.let { LinkImage(it) },
    )

    @Test
    fun aLinkPostGetsABlockWithHostTitleAndFavicon() {
        val url = "https://www.golero.pl/polska/nowe-ustalenia/"
        val ui = map(testPost(type = PostType.Link, link = url, contentLinks = listOf(preview(url, title = "Nowe &amp; ważne"))))
        val link = assertNotNullLink(ui.link)
        assertEquals(url, link.url)
        assertEquals("golero.pl", link.host)
        assertEquals("Nowe & ważne", link.title)
        assertEquals("https://www.youtube.com/favicon.ico", link.faviconUrl)
    }

    private fun assertNotNullLink(link: pl.hejtownik.designsystem.component.LinkBlockUi?): pl.hejtownik.designsystem.component.LinkBlockUi {
        assertTrue(link != null, "expected a link block")
        return link
    }

    @Test
    fun aLinkPostWithoutAPreviewStillShowsItsHost() {
        val link = assertNotNullLink(map(testPost(type = PostType.Link, link = "https://example.com:8443/a?b=c")).link)
        assertEquals("example.com", link.host)
        assertNull(link.title)
        assertNull(link.faviconUrl)
    }

    @Test
    fun aFaviconFromAnotherSiteIsNotLoaded() {
        val url = "https://golero.pl/a"
        val ui = map(testPost(type = PostType.Link, link = url, contentLinks = listOf(preview(url, favicon = "https://golero.pl/favicon.ico"))))
        assertNull(ui.link?.faviconUrl)
        assertEquals("golero.pl", ui.link?.host, "the card is still there, with its text")
    }

    @Test
    fun aFaviconFromAnotherSiteIsKeptApartForTheSwitchPodgladyZInnychStron() {
        val url = "https://golero.pl/a"
        val ui = map(testPost(type = PostType.Link, link = url, contentLinks = listOf(preview(url, favicon = "https://golero.pl/favicon.ico"))))
        assertNull(ui.link?.faviconUrl, "never loaded unasked")
        assertEquals("https://golero.pl/favicon.ico", ui.link?.otherSiteFaviconUrl, "offered to the switch")
    }

    @Test
    fun aTrustedFaviconIsLoadedAndNotOfferedAgain() {
        val url = "https://www.golero.pl/polska/"
        val ui = map(testPost(type = PostType.Link, link = url, contentLinks = listOf(preview(url))))
        assertEquals("https://www.youtube.com/favicon.ico", ui.link?.faviconUrl)
        assertNull(ui.link?.otherSiteFaviconUrl)
    }

    @Test
    fun aFaviconOverPlainHttpIsDropped() {
        val url = "https://golero.pl/a"
        val ui = map(testPost(type = PostType.Link, link = url, contentLinks = listOf(preview(url, favicon = "http://golero.pl/favicon.ico"))))
        assertNull(ui.link?.faviconUrl)
        assertNull(ui.link?.otherSiteFaviconUrl, "plain http is not offered to the switch either")
    }

    @Test
    fun theLinkThePostPointsToIsPreferredOverOtherPreviews() {
        val ui = map(
            testPost(
                type = PostType.Link,
                link = "https://b.example/post",
                contentLinks = listOf(preview("https://a.example/x", title = "A"), preview("https://b.example/post", title = "B")),
            ),
        )
        assertEquals("B", ui.link?.title)
    }

    @Test
    fun aLinkThatMayNotBeOpenedMakesNoBlock() {
        for (url in listOf("javascript:alert(1)", "intent://x#Intent;end", "file:///sdcard/x", "https://good@evil.example/", "not a url")) {
            assertNull(map(testPost(type = PostType.Link, link = url)).link, url)
        }
    }

    @Test
    fun onlyLinkPostsGetALinkBlock() {
        val url = "https://golero.pl/a"
        assertNull(map(testPost(type = PostType.Discussion, link = url, contentLinks = listOf(preview(url)))).link)
        assertNull(map(testPost(type = PostType.Article, link = url)).link)
    }



    @Test
    fun anOfferGetsItsPricesCouponAndTheStore() {
        val ui = map(
            testPost(
                type = PostType.Offer,
                link = "https://www.aliexpress.com/item/1005",
                regularPrice = "180",
                salePrice = "161",
                couponCode = "RABAT10",
            ),
        )
        val offer = ui.offer
        assertTrue(offer != null, "expected an offer block")
        assertEquals(PostPriceUi(sale = "161 zł", regular = "180 zł", coupon = "RABAT10"), offer.price)
        assertEquals("https://www.aliexpress.com/item/1005", offer.storeUrl)
        assertEquals("aliexpress.com", offer.storeHost)
    }

    @Test
    fun anOfferWithoutPriceOrStoreHasNoBlock() {
        assertNull(map(testPost(type = PostType.Offer)).offer)
    }

    @Test
    fun anOfferWhoseStoreMayNotBeOpenedKeepsThePriceButHasNoStoreButton() {
        val offer = map(testPost(type = PostType.Offer, link = "javascript:alert(1)", salePrice = "10")).offer
        assertTrue(offer != null)
        assertEquals("10 zł", offer.price?.sale)
        assertNull(offer.storeUrl)
        assertNull(offer.storeHost)
    }

    @Test
    fun onlyOffersGetAnOfferBlock() {
        assertNull(map(testPost(type = PostType.Discussion, salePrice = "10", link = "https://x.example/")).offer)
    }



    @Test
    fun aMaskedPostCarriesNothingThatCouldLoadOrGiveItAway() {
        val url = "https://golero.pl/a"
        val post = testPost(
            type = PostType.Link,
            nsfw = true,
            content = "Treść 18+",
            images = listOf(postImage("a")),
            link = url,
            contentLinks = listOf(preview(url)),
            salePrice = "5",
        )
        val ui = map(post)
        assertEquals("Treści 18+", ui.maskReason)
        assertEquals("", ui.contentMarkdown)
        assertEquals(emptyList(), ui.images)
        assertNull(ui.link)
        assertNull(ui.offer)

        assertEquals(post.title, ui.title)
        assertEquals(listOf("kotlin", "android"), ui.tags)
        assertEquals("kasia", ui.authorName)
    }

    @Test
    fun aMaskedDiscussionDropsItsGeneratedTitleWhateverItMatchesButAnArticleKeepsIt() {
        assertEquals("", map(testPost(title = "Mój tytuł", excerpt = "Zupełnie inny początek", nsfw = true)).title)
        assertEquals("", map(testPost(title = "Pierwsza linia", excerpt = "Pierwsza linia i reszta", nsfw = true)).title)
        assertEquals("Mój tytuł", map(testPost(title = "Mój tytuł", excerpt = "Inny początek", type = PostType.Article, nsfw = true)).title)
    }

    @Test
    fun onceRevealedADiscussionTitleThatIsNotTheStartOfTheTextShows() {
        assertEquals("Mój tytuł", map(testPost(title = "Mój tytuł", excerpt = "Zupełnie inny początek", nsfw = true), revealed = true).title)
        assertEquals("", map(testPost(title = "Pierwsza linia", excerpt = "Pierwsza linia i reszta", nsfw = true), revealed = true).title)
    }

    @Test
    fun aMaskedOfferHidesItsPriceUntilRevealed() {
        val post = testPost(type = PostType.Offer, warContent = true, salePrice = "5", link = "https://x.example/o")
        assertNull(map(post).offer)
        assertEquals("5 zł", map(post, revealed = true).offer?.price?.sale)
    }

    @Test
    fun revealingTakesTheMaskOffAndBringsEverythingBack() {
        val post = testPost(controversial = true, content = "Treść", images = listOf(postImage("a")))
        val ui = map(post, revealed = true)
        assertNull(ui.maskReason)
        assertEquals("Treść", ui.contentMarkdown)
        assertEquals(1, ui.images.size)
    }

    @Test
    fun theReasonFollowsTheSamePriorityAsOnTheCard() {
        assertEquals("Treści 18+", map(testPost(nsfw = true, warContent = true, controversial = true, masked = true)).maskReason)
        assertEquals("Treści o wojnie", map(testPost(warContent = true, controversial = true, masked = true)).maskReason)
        assertEquals("Treści kontrowersyjne", map(testPost(controversial = true, masked = true)).maskReason)
        assertEquals("Treść ukryta", map(testPost(masked = true)).maskReason)
    }



    private val uploaded = PostVideo(
        urls = mapOf("1080p" to "https://cdn.hejto.pl/uploads/posts/videos/1080p/a.mp4", "thumbnail" to "https://cdn.hejto.pl/uploads/posts/videos/thumbnail/a.jpg"),
        type = "video",
        uuid = "u-1",
    )

    @Test
    fun theScreenCarriesTheVideoThenEveryPreviewUpToTheLimit() {
        val links = (1..8).map { ContentLink(url = "https://a.example/$it", title = "Link $it") }
        val media = map(testPost(video = uploaded, contentLinks = links)).media
        assertEquals(5, media.size)
        assertTrue(media.first() is MediaUi.UploadedVideo)
        assertEquals(listOf("Link 1", "Link 2", "Link 3", "Link 4"), media.drop(1).map { (it as MediaUi.LinkPreview).title })
    }

    @Test
    fun aLinkPostKeepsItsLinkBlockAndAlsoGetsAPreview() {
        val url = "https://golero.pl/a"
        val ui = map(testPost(type = PostType.Link, link = url, contentLinks = listOf(preview(url))))
        assertEquals(url, ui.link?.url)
        assertEquals(url, (ui.media.single() as MediaUi.LinkPreview).url)
    }

    @Test
    fun aDiscussionWithALinkInItShowsAPreviewEvenThoughItHasNoLinkBlock() {
        val ui = map(testPost(type = PostType.Discussion, contentLinks = listOf(preview("https://www.youtube.com/watch?v=abc"))))
        assertNull(ui.link)
        assertTrue((ui.media.single() as MediaUi.LinkPreview).showPlayBadge)
    }

    @Test
    fun aMaskedScreenCarriesNoMediaUntilItIsRevealed() {
        val post = testPost(nsfw = true, video = uploaded, contentLinks = listOf(preview("https://golero.pl/a")))
        assertEquals(emptyList(), map(post).media)
        assertEquals(2, map(post, revealed = true).media.size)
    }
}
