package pl.hejtownik.android.media

import pl.hejtownik.android.feed.testPost
import pl.hejtownik.core.model.ContentLink
import pl.hejtownik.core.model.LinkImage
import pl.hejtownik.core.model.PostType
import pl.hejtownik.core.model.PostVideo
import pl.hejtownik.android.feed.postImage
import pl.hejtownik.designsystem.component.MediaUi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MediaMapperTest {

    private fun video(
        file: String? = "https://cdn.hejto.pl/uploads/posts/videos/1080p/a.mp4",
        thumbnail: String? = "https://cdn.hejto.pl/uploads/posts/videos/thumbnail/a.jpg",
        uuid: String? = "u-1",
    ) = PostVideo(urls = listOfNotNull(file?.let { "1080p" to it }, thumbnail?.let { "thumbnail" to it }).toMap(), type = "video", uuid = uuid)

    private fun link(
        url: String = "https://golero.pl/a",
        type: String? = "rich",
        title: String? = "Tytuł",
        description: String? = "Opis",
        site: String? = "Golero",
        image: String? = "https://i.ytimg.com/vi/a/hqdefault.jpg",
        favicon: String? = "https://www.youtube.com/favicon.png",
    ) = ContentLink(
        url = url,
        type = type,
        title = title,
        description = description,
        site = site,
        images = listOfNotNull(image?.let { LinkImage(it, 1200, 630) }),
        favicon = favicon?.let { LinkImage(it) },
    )

    private fun media(vararg links: ContentLink, video: PostVideo? = null, limit: Int = DETAIL_MEDIA_LIMIT) =
        mediaOf(testPost(contentLinks = links.toList(), video = video), limit)

    private fun previews(vararg links: ContentLink): List<MediaUi.LinkPreview> = media(*links).filterIsInstance<MediaUi.LinkPreview>()

    @Test
    fun anUploadedVideoBecomesAnUploadedVideoWithItsStill() {
        val only = media(video = video()).single()
        val uploaded = assertIs<MediaUi.UploadedVideo>(only)
        assertEquals("https://cdn.hejto.pl/uploads/posts/videos/1080p/a.mp4", uploaded.videoUrl)
        assertEquals("https://cdn.hejto.pl/uploads/posts/videos/thumbnail/a.jpg", uploaded.thumbnailUrl)
        assertEquals("video:u-1", uploaded.key)
    }

    @Test
    fun aPostWithoutAVideoOrLinksHasNoMedia() {
        assertEquals(emptyList(), media())
    }

    @Test
    fun aVideoWithoutAFileHasNothingToShow() {
        assertEquals(emptyList(), media(video = video(file = null)), "a thumbnail alone is not a video")
        assertEquals(emptyList(), media(video = PostVideo(urls = emptyMap(), type = "video", uuid = "u")))
    }

    @Test
    fun aVideoThatIsNotOnHttpsIsNeverPlayed() {
        val hostile = listOf(
            "http://cdn.hejto.pl/a.mp4", "file:///sdcard/a.mp4", "content://media/external/video/1", "javascript:alert(1)", "ftp://cdn.hejto.pl/a.mp4",
            "https://user:pw@cdn.hejto.pl/a.mp4", "//cdn.hejto.pl/a.mp4", "/uploads/a.mp4", "rtsp://cdn.hejto.pl/a.mp4",
        )
        for (file in hostile) {
            assertEquals(emptyList(), media(video = video(file = file)), file)
        }
    }

    @Test
    fun theAddressHandedToThePlayerIsTheNormalisedOne() {

        val uploaded = assertIs<MediaUi.UploadedVideo>(media(video = video(file = "HTTPS://cdn.hejto.pl/a.mp4")).single())
        assertEquals("https://cdn.hejto.pl/a.mp4", uploaded.videoUrl)
    }

    @Test
    fun anAddressWithABlankInItIsNeverPlayed() {
        for (file in listOf(" https://cdn.hejto.pl/a.mp4", "https://cdn.hejto.pl/a.mp4 ", "https://cdn.hejto.pl/a b.mp4")) {
            assertEquals(emptyList(), media(video = video(file = file)), "'$file'")
        }
    }

    @Test
    fun aStillThatIsNotOnHttpsIsNotLoadedButTheVideoStays() {
        val uploaded = assertIs<MediaUi.UploadedVideo>(media(video = video(thumbnail = "http://cdn.hejto.pl/t.jpg")).single())
        assertNull(uploaded.thumbnailUrl)
        assertNull(assertIs<MediaUi.UploadedVideo>(media(video = video(thumbnail = null)).single()).thumbnailUrl)
    }

    @Test
    fun aVideoWithoutAnIdStillGetsAKey() {
        assertEquals("video", assertIs<MediaUi.UploadedVideo>(media(video = video(uuid = null)).single()).key.substringBefore(':'))
    }

    @Test
    fun aLinkBecomesAPreviewWithItsCleanedText() {
        val preview = previews(
            link(
                url = "https://golero.pl/a?x=1",
                title = "Nowe &amp; ważne &#8211; ${Char(0x200B)}wiadomości",
                description = "  Opis   w\ndwóch liniach &quot;ok&quot;  ",
                site = "Golero",
            ),
        ).single()
        assertEquals("https://golero.pl/a?x=1", preview.url)
        assertEquals("golero.pl", preview.host)
        assertEquals("Nowe & ważne – wiadomości", preview.title)
        assertEquals("Opis w dwóch liniach \"ok\"", preview.description)
        assertEquals("Golero", preview.site)
        assertEquals("https://i.ytimg.com/vi/a/hqdefault.jpg", preview.imageUrl)
        assertEquals("https://www.youtube.com/favicon.png", preview.faviconUrl)
        assertEquals("link:https://golero.pl/a?x=1", preview.key)
    }

    @Test
    fun missingOrBlankTextIsNull() {
        val preview = previews(link(title = "   ", description = null, site = "", image = null, favicon = null)).single()
        assertNull(preview.title)
        assertNull(preview.description)
        assertNull(preview.site)
        assertNull(preview.imageUrl)
        assertNull(preview.faviconUrl)
    }

    @Test
    fun aLongDescriptionIsCutToABoundedLength() {
        val description = assertIs<String>(previews(link(description = "słowo ".repeat(500))).single().description)
        assertTrue(description.length <= DESCRIPTION_MAX_CHARS + 1, "${description.length}")
        assertTrue(description.endsWith("…"), description.takeLast(10))
    }

    @Test
    fun theHostIsLowerCaseWithoutWwwAndPort() {
        assertEquals("youtube.com", previews(link(url = "https://WWW.YouTube.com:443/watch?v=abc")).single().host)
    }

    @Test
    fun aPictureOrFaviconThatIsNotOnHttpsIsNotLoaded() {
        val preview = previews(link(image = "http://golero.pl/a.png", favicon = "http://golero.pl/favicon.ico")).single()
        assertNull(preview.imageUrl)
        assertNull(preview.faviconUrl)

        val second = previews(
            ContentLink(url = "https://golero.pl/a", images = listOf(LinkImage("http://x/a.png"), LinkImage("file:///a.png"), LinkImage("https://i.ytimg.com/b.png"))),
        ).single()
        assertEquals("https://i.ytimg.com/b.png", second.imageUrl)
    }

    @Test
    fun aLinkThatMayNotBeOpenedMakesNoPreview() {
        val hostile = listOf(
            "javascript:alert(1)", "intent://x#Intent;scheme=http;end", "file:///etc/passwd", "content://x/y", "data:text/html,x", "mailto:a@b.pl", "tel:112",
            "ftp://golero.pl/a", "//golero.pl/a", "golero.pl/a", "https://user@golero.pl/a", "https://golero.pl\\@evil.example/", "https://go lero.pl/a", "", "https://",
        )
        for (url in hostile) {
            assertEquals(emptyList(), previews(link(url = url)), url)
        }
    }

    @Test
    fun aLinkThatIsOnlyHttpIsStillAPreviewBecauseItIsOnlyOpenedNeverLoaded() {
        val preview = previews(link(url = "http://old.example/page")).single()
        assertEquals("http://old.example/page", preview.url)
        assertEquals("old.example", preview.host)
    }

    @Test
    fun linksToHejtoItselfMakeNoPreview() {
        for (url in listOf("https://www.hejto.pl/wpis/jakis-wpis", "https://hejto.pl/uzytkownik/kasia", "https://cdn.hejto.pl/x")) {
            assertEquals(emptyList(), previews(link(url = url)), url)
        }
        assertEquals(1, previews(link(url = "https://nothejto.pl/a")).size, "only hejto.pl and its subdomains")
        assertEquals(1, previews(link(url = "https://hejto.pl.evil.example/a")).size)
    }

    @Test
    fun theSameLinkTwiceIsOnePreview() {
        val urls = previews(link(url = "https://golero.pl/a"), link(url = "https://golero.pl/b"), link(url = "https://golero.pl/a", title = "Drugi")).map { it.url }
        assertEquals(listOf("https://golero.pl/a", "https://golero.pl/b"), urls)
        assertEquals("Tytuł", previews(link(url = "https://golero.pl/a"), link(url = "https://golero.pl/a", title = "Drugi")).single().title, "the first one wins")
    }

    @Test
    fun aLinkGetsAPlayBadgeWhenThePostMarksItAsVideoOrItsHostIsAVideoSite() {
        assertTrue(previews(link(url = "https://polskieradio24.pl/a", type = "video")).single().showPlayBadge)
        assertTrue(previews(link(url = "https://www.youtube.com/watch?v=abc", type = "rich")).single().showPlayBadge)
        assertTrue(previews(link(url = "https://streamable.com/g8l1sj", type = "video")).single().showPlayBadge)
        assertTrue(previews(link(url = "https://vm.tiktok.com/ZMabc/", type = "rich")).single().showPlayBadge)
        assertFalse(previews(link(url = "https://golero.pl/a", type = "rich")).single().showPlayBadge)
        assertFalse(previews(link(url = "https://youtube.com.evil.example/watch?v=abc", type = "rich")).single().showPlayBadge)
    }

    @Test
    fun theVideoComesFirstThenTheLinksInTheirOrder() {
        val all = media(link(url = "https://a.example/1"), link(url = "https://b.example/2"), video = video())
        assertEquals(listOf("video:u-1", "link:https://a.example/1", "link:https://b.example/2"), all.map { it.key })
    }

    @Test
    fun theLimitCutsTheList() {
        val many = (1..9).map { link(url = "https://a.example/$it") }.toTypedArray()
        assertEquals(DETAIL_MEDIA_LIMIT, media(*many).size)
        assertEquals(2, media(*many, video = video(), limit = 2).size)
        assertEquals("video:u-1", media(*many, video = video(), limit = 2).first().key)
    }

    @Test
    fun theFeedShowsOneThingPreferringTheVideoThenAVideoLinkThenAnyLink() {
        fun feed(vararg links: ContentLink, video: PostVideo? = null) = feedMediaOf(testPost(contentLinks = links.toList(), video = video)).map { it.key }
        assertEquals(listOf("video:u-1"), feed(link(url = "https://a.example/1"), video = video()))
        assertEquals(listOf("link:https://www.youtube.com/watch?v=abc"), feed(link(url = "https://a.example/1"), link(url = "https://www.youtube.com/watch?v=abc")))
        assertEquals(listOf("link:https://a.example/1"), feed(link(url = "https://a.example/1"), link(url = "https://a.example/2")))
        assertEquals(emptyList(), feed())
    }

    private val postLink = "https://www.youtube.com/watch?v=x62SWQr22L4"

    private fun linkPost(vararg own: pl.hejtownik.core.model.ImageRef, type: PostType = PostType.Link, postsLink: String? = postLink) =
        testPost(type = type, link = postsLink, images = own.toList(), contentLinks = listOf(link(url = postLink)))

    @Test
    fun aLinkPostThatHasItsOwnPictureGetsATextOnlyPreviewOfItsLink() {
        val post = linkPost(postImage())
        for (preview in listOf(mediaOf(post, DETAIL_MEDIA_LIMIT).single(), feedMediaOf(post).single())) {
            val card = assertIs<MediaUi.LinkPreview>(preview)
            assertNull(card.imageUrl, "the picture is already the post's own")
            assertEquals("Tytuł", card.title)
            assertEquals("youtube.com", card.host)
            assertTrue(card.showPlayBadge, "the play badge stays: it is not a picture")
        }
    }

    @Test
    fun aLinkPostWithoutAPictureOfItsOwnKeepsThePreviewPicture() {
        val card = assertIs<MediaUi.LinkPreview>(mediaOf(linkPost(), DETAIL_MEDIA_LIMIT).single())
        assertEquals("https://i.ytimg.com/vi/a/hqdefault.jpg", card.imageUrl)
    }

    @Test
    fun theVideoEntriesOfAPostsImagesAreNoPicture() {
        val card = assertIs<MediaUi.LinkPreview>(mediaOf(linkPost(postImage(type = "video")), DETAIL_MEDIA_LIMIT).single())
        assertEquals("https://i.ytimg.com/vi/a/hqdefault.jpg", card.imageUrl)
    }

    @Test
    fun aPictureThatCannotBeShownDoesNotCountAsTheOwnOne() {
        val card = assertIs<MediaUi.LinkPreview>(mediaOf(linkPost(postImage(scheme = "http")), DETAIL_MEDIA_LIMIT).single())
        assertEquals("https://i.ytimg.com/vi/a/hqdefault.jpg", card.imageUrl)
    }

    @Test
    fun aLinkPostWhoseLinkIsOnlyInItsPreviewsIsTreatedTheSame() {
        val post = linkPost(postImage(), postsLink = null)
        assertNull(assertIs<MediaUi.LinkPreview>(mediaOf(post, DETAIL_MEDIA_LIMIT).single()).imageUrl)
    }

    @Test
    fun aLinkPostWhoseLinkIsSpelledDifferentlyInItsPreviewIsStillTheSameLink() {

        val post = testPost(
            type = PostType.Link,
            link = "https://youtu.be/3v7FA9Pztr4",
            images = listOf(postImage()),
            contentLinks = listOf(link(url = "https://www.youtube.com/watch?v=3v7FA9Pztr4&feature=youtu.be")),
        )
        assertNull(assertIs<MediaUi.LinkPreview>(mediaOf(post, DETAIL_MEDIA_LIMIT).single()).imageUrl)
        assertNull(assertIs<MediaUi.LinkPreview>(feedMediaOf(post).single()).imageUrl)
    }

    @Test
    fun aLinkPostKeepsThePictureOfItsSecondLink() {
        val other = "https://i.ytimg.com/vi/second/hqdefault.jpg"
        val post = testPost(
            type = PostType.Link,
            link = "https://youtu.be/3v7FA9Pztr4",
            images = listOf(postImage()),
            contentLinks = listOf(link(url = "https://www.youtube.com/watch?v=3v7FA9Pztr4"), link(url = "https://www.youtube.com/watch?v=dQw4w9WgXcQ", image = other)),
        )
        val cards = mediaOf(post, DETAIL_MEDIA_LIMIT).map { assertIs<MediaUi.LinkPreview>(it) }
        assertNull(cards[0].imageUrl)
        assertEquals(other, cards[1].imageUrl)
    }

    @Test
    fun aDiscussionWithPicturesKeepsThePictureOfAnotherLinkInIt() {

        val post = testPost(type = PostType.Discussion, images = listOf(postImage()), contentLinks = listOf(link(url = postLink)))
        assertEquals("https://i.ytimg.com/vi/a/hqdefault.jpg", assertIs<MediaUi.LinkPreview>(mediaOf(post, DETAIL_MEDIA_LIMIT).single()).imageUrl)
    }

    @Test
    fun onlyThePreviewOfThePostsOwnLinkLosesItsPicture() {
        val other = "https://i.ytimg.com/other"
        val post = testPost(
            type = PostType.Link,
            link = postLink,
            images = listOf(postImage()),
            contentLinks = listOf(link(url = postLink), link(url = "https://www.youtube.com/watch?v=dQw4w9WgXcQ", image = other)),
        )
        val cards = mediaOf(post, DETAIL_MEDIA_LIMIT).map { assertIs<MediaUi.LinkPreview>(it) }
        assertNull(cards[0].imageUrl)
        assertEquals(other, cards[1].imageUrl)
    }

    @Test
    fun aPictureFromAnotherSiteIsNeverLoadedSoThePreviewIsTextOnly() {
        val card = previews(link(url = "https://golero.pl/a", image = "https://golero.pl/wp-content/a.png", favicon = "https://golero.pl/favicon.png")).single()
        assertNull(card.imageUrl)
        assertNull(card.faviconUrl)
        assertEquals("Tytuł", card.title)
        assertEquals("golero.pl", card.host)
    }

    @Test
    fun theFirstPictureOnATrustedHostIsTheOneThatIsLoaded() {
        val card = previews(
            ContentLink(
                url = "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
                images = listOf(LinkImage("https://tracker.example/a.png"), LinkImage("https://i.ytimg.com/vi/x/hq.jpg")),
                favicon = LinkImage("https://www.youtube.com/favicon.ico"),
            ),
        ).single()
        assertEquals("https://i.ytimg.com/vi/x/hq.jpg", card.imageUrl)
        assertEquals("https://www.youtube.com/favicon.ico", card.faviconUrl)
    }

    @Test
    fun lookAlikeImageHostsAreNotTrusted() {
        for (host in listOf("i.ytimg.com.evil.example", "evil-ytimg.com", "cdn.hejto.pl.evil.example", "streamable.com.evil.example")) {
            assertNull(previews(link(url = "https://golero.pl/a", image = "https://$host/a.png")).single().imageUrl, host)
        }
    }

    @Test
    fun aPictureFromAnotherSiteIsKeptApartForTheSwitchAndNeverInTheLoadedFields() {
        val card = previews(link(url = "https://golero.pl/a", image = "https://golero.pl/wp-content/a.png", favicon = "https://golero.pl/favicon.png")).single()
        assertNull(card.imageUrl)
        assertNull(card.faviconUrl)
        assertEquals("https://golero.pl/wp-content/a.png", card.otherSiteImageUrl)
        assertEquals("https://golero.pl/favicon.png", card.otherSiteFaviconUrl)
    }

    @Test
    fun aTrustedPictureIsLoadedAsBeforeAndIsNotAlsoOffered() {
        val card = previews(link(url = "https://www.youtube.com/watch?v=dQw4w9WgXcQ", image = "https://i.ytimg.com/vi/x/hq.jpg", favicon = "https://www.youtube.com/favicon.ico")).single()
        assertEquals("https://i.ytimg.com/vi/x/hq.jpg", card.imageUrl)
        assertEquals("https://www.youtube.com/favicon.ico", card.faviconUrl)
        assertNull(card.otherSiteImageUrl, "a picture that loads anyway needs no switch")
        assertNull(card.otherSiteFaviconUrl)
    }

    @Test
    fun theFirstTrustedPictureWinsAndTheOthersAreNotOfferedInsteadOfIt() {
        val card = previews(
            ContentLink(
                url = "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
                images = listOf(LinkImage("https://tracker.example/a.png"), LinkImage("https://i.ytimg.com/vi/x/hq.jpg")),
            ),
        ).single()
        assertEquals("https://i.ytimg.com/vi/x/hq.jpg", card.imageUrl)
        assertNull(card.otherSiteImageUrl)
    }

    @Test
    fun whenOnlyAStrangersPictureExistsTheFirstHttpsOneIsTheOneOffered() {
        val card = previews(
            ContentLink(
                url = "https://golero.pl/a",
                images = listOf(LinkImage("http://insecure.example/a.png"), LinkImage("https://cdn.golero.pl/b.png"), LinkImage("https://other.example/c.png")),
            ),
        ).single()
        assertNull(card.imageUrl)
        assertEquals("https://cdn.golero.pl/b.png", card.otherSiteImageUrl)
    }

    @Test
    fun theSwitchNeverOffersAnAddressThatIsNotHttps() {
        for (address in listOf("http://golero.pl/a.png", "file:///sdcard/a.png", "content://media/external/images/1", "javascript:alert(1)", "ftp://golero.pl/a.png", "//golero.pl/a.png", "/a.png", "https://user:pw@golero.pl/a.png")) {
            val card = previews(link(url = "https://golero.pl/a", image = address, favicon = address)).single()
            assertNull(card.imageUrl, address)
            assertNull(card.otherSiteImageUrl, address)
            assertNull(card.faviconUrl, address)
            assertNull(card.otherSiteFaviconUrl, address)
        }
    }

    @Test
    fun lookAlikeHostsAreStrangersTooSoTheyAreOnlyEverOfferedNeverLoadedUnasked() {
        for (host in listOf("i.ytimg.com.evil.net", "evil-ytimg.com", "cdn.hejto.pl.evil.net", "streamable.com.evil.net")) {
            val card = previews(link(url = "https://golero.pl/a", image = "https://$host/a.png", favicon = "https://$host/f.png")).single()
            assertNull(card.imageUrl, host)
            assertNull(card.faviconUrl, host)
            assertEquals("https://$host/a.png", card.otherSiteImageUrl, host)
            assertEquals("https://$host/f.png", card.otherSiteFaviconUrl, host)
        }
    }

    @Test
    fun theOwnPictureOfALinkPostIsStillNotDrawnTwiceWhateverTheSwitchSays() {
        val postsLink = "https://golero.pl/a"
        val post = testPost(
            type = PostType.Link,
            link = postsLink,
            images = listOf(postImage("own")),
            contentLinks = listOf(link(url = postsLink, image = "https://golero.pl/p.png", favicon = "https://golero.pl/f.png")),
        )
        val card = mediaOf(post, DETAIL_MEDIA_LIMIT).filterIsInstance<MediaUi.LinkPreview>().single()
        assertNull(card.imageUrl)
        assertNull(card.otherSiteImageUrl, "the post already shows its picture: the switch must not bring a second one")
        assertEquals("https://golero.pl/f.png", card.otherSiteFaviconUrl, "the small icon is not the picture, it stays offered")
    }

    @Test
    fun aHostWithNonAsciiLettersIsShownAsPunycodeNeverAsLookAlikeLetters() {
        val cyrillicE = Char(0x0435)
        val card = previews(link(url = "https://youtub${cyrillicE}.com/watch?v=dQw4w9WgXcQ")).single()
        assertTrue(card.host.all { it.code < 128 }, card.host)
        assertTrue(card.host.startsWith("xn--"), card.host)
        assertTrue(card.host != "youtube.com")
        assertFalse(card.showPlayBadge, "a look-alike is not YouTube")
    }

    @Test
    fun aHostThatCannotBeWrittenInAsciiMakesNoPreview() {
        val zwj = Char(0x200D)
        for (url in listOf("https://${"a".repeat(70)}${Char(0x0435)}.com/a", "https://a${zwj}b.com/a")) {
            assertEquals(emptyList(), previews(link(url = url)), url)
        }
    }

    @Test
    fun anUploadedVideoFromAnotherHostIsNeverPlayed() {
        for (file in listOf(
            "https://evil.example/a.mp4", "https://cdn.hejto.pl.evil.example/a.mp4", "https://evilhejto.pl/a.mp4", "https://hejto.pl@evil.example/a.mp4",
            "https://streamable.com/a.mp4", "http://cdn.hejto.pl/a.mp4", "https://cdn.hejto.pl:8443/a.mp4",
        )) {
            assertEquals(emptyList(), media(video = video(file = file)), file)
        }
        for (file in listOf("https://cdn.hejto.pl/a.mp4", "https://hejto.pl/a.mp4", "https://a.b.hejto.pl/a.mp4")) {
            assertIs<MediaUi.UploadedVideo>(media(video = video(file = file)).single(), file)
        }
    }

    @Test
    fun aStillFromAnotherHostIsNotLoadedButTheVideoStays() {
        for (still in listOf("https://evil.example/t.jpg", "https://cdn.hejto.pl.evil.example/t.jpg", "http://cdn.hejto.pl/t.jpg")) {
            assertNull(assertIs<MediaUi.UploadedVideo>(media(video = video(thumbnail = still)).single()).thumbnailUrl, still)
        }
    }

    @Test
    fun aVeryLongTitleAndSiteNameAreCut() {
        val card = previews(link(title = "t".repeat(5_000), site = "s".repeat(5_000))).single()
        assertTrue(assertIs<String>(card.title).length <= TITLE_MAX_CHARS + 1, "${card.title?.length}")
        assertTrue(assertIs<String>(card.site).length <= TITLE_MAX_CHARS + 1, "${card.site?.length}")
    }
}
