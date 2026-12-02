package pl.hejtownik.core.model

import pl.hejtownik.core.api.HejtoJson
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.testing.readFixture
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PostVideoTest {

    private val json = HejtoJson.default

    private val author = """{"username":"alice"}"""
    private val createdAt = """"created_at":"2026-10-01T14:22:14+02:00""""

    private fun post(extra: String = ""): Post = json.decodeFromString(
        Post.serializer(),
        """{"slug":"s","uuid":"u","author":$author,$createdAt${if (extra.isEmpty()) "" else ",$extra"}}""",
    )

    private fun postWithLink(link: String): Post = post(""""content_links":[$link]""")

    @Test
    fun recordedVideoFeedDecodesTheUploadedVideoOfEveryPost() {
        val page = json.decodeFromString(Page.serializer(Post.serializer()), readFixture("posts_video_limit3.json"))
        assertEquals(3, page.items.size)
        for (post in page.items) {
            val video = assertNotNull(post.video, "${post.slug}: the post carries a video")
            assertEquals("video", video.type)
            assertTrue(video.uuid.orEmpty().isNotBlank(), "uuid")
            assertTrue(video.videoUrl().orEmpty().startsWith("https://"), "the file to play: ${video.videoUrl()}")
            assertTrue(video.thumbnailUrl().orEmpty().startsWith("https://"), "the picture to show first: ${video.thumbnailUrl()}")

            assertTrue(video.videoUrl() != video.thumbnailUrl())
        }
    }

    @Test
    fun aPostWithoutAVideoHasNone() {
        for (fixture in listOf("post_discussion.json", "post_article.json", "post_link.json")) {
            assertNull(json.decodeFromString(Post.serializer(), readFixture(fixture)).video, fixture)
        }
        assertNull(post().video, "the field absent")
    }

    @Test
    fun anEmptyVideoInAnyPhpShapeIsNoVideo() {
        assertNull(post(""""video":null""").video)
        assertNull(post(""""video":[]""").video, "PHP serialises an empty object as an empty array")
        assertNull(post(""""video":{}""").video)
    }

    @Test
    fun aVideoThatCannotBeReadIsNoVideoAndNeverCostsThePost() {
        assertNull(post(""""video":"https://cdn.example/a.mp4"""").video, "a string")
        assertNull(post(""""video":{"urls":{"1080p":{"nested":1}}}""").video, "a url that is not text")
        assertEquals("s", post(""""video":42""").slug)
    }

    @Test
    fun theVideoIsReadFromItsUrlsMap() {
        val video = assertNotNull(
            post(""""video":{"urls":{"1080p":"https://cdn.example/v/1080.mp4","thumbnail":"https://cdn.example/t.jpg"},"type":"video","uuid":"abc"}""").video,
        )
        assertEquals("https://cdn.example/v/1080.mp4", video.videoUrl())
        assertEquals("https://cdn.example/t.jpg", video.thumbnailUrl())
        assertEquals("video", video.type)
        assertEquals("abc", video.uuid)
    }

    @Test
    fun theHighestQualityIsTheFileToPlay() {
        val video = assertNotNull(
            post(""""video":{"urls":{"480p":"https://c/480.mp4","1080p":"https://c/1080.mp4","720p":"https://c/720.mp4","thumbnail":"https://c/t.jpg"}}""").video,
        )
        assertEquals("https://c/1080.mp4", video.videoUrl())
    }

    @Test
    fun aVideoWithOnlyAThumbnailHasNothingToPlay() {
        val video = assertNotNull(post(""""video":{"urls":{"thumbnail":"https://c/t.jpg"},"type":"video"}""").video)
        assertNull(video.videoUrl(), "the thumbnail is a picture, not a video file")
        assertEquals("https://c/t.jpg", video.thumbnailUrl())
    }

    @Test
    fun aVideoWhoseUrlsAreAnEmptyPhpArrayHasNothingToPlay() {
        val video = assertNotNull(post(""""video":{"urls":[],"type":"video","uuid":"abc"}""").video)
        assertNull(video.videoUrl())
        assertNull(video.thumbnailUrl())
    }

    @Test
    fun anUnnamedQualityIsPlayedWhenItIsTheOnlyFile() {
        val video = assertNotNull(post(""""video":{"urls":{"original":"https://c/o.mp4","thumbnail":"https://c/t.jpg"}}""").video)
        assertEquals("https://c/o.mp4", video.videoUrl())
    }

    @Test
    fun aRecordedStreamableLinkCarriesItsVideoFile() {
        val post = json.decodeFromString(Post.serializer(), readFixture("post_content_link_video_streamable.json"))
        val link = post.contentLinks.single()
        assertEquals("video", link.type)
        assertEquals("Streamable", link.site)
        val file = link.videos.single()
        assertTrue(file.url.startsWith("https://"), file.url)
        assertTrue(link.images.isNotEmpty() && link.images.first().url.startsWith("https://"), "the preview picture")
        assertNull(post.video, "a link's video is not an uploaded one")
    }

    @Test
    fun aRecordedYoutubeVideoLinkCarriesItsEmbedPageWithSize() {
        val link = json.decodeFromString(Post.serializer(), readFixture("post_content_link_video_youtube.json")).contentLinks.single()
        assertEquals("video", link.type)
        val embed = link.videos.single()
        assertTrue(embed.url.startsWith("https://www.youtube.com/embed/"), embed.url)
        assertEquals(640, embed.width)
        assertEquals(360, embed.height)
    }

    @Test
    fun aRecordedYoutubeLinkTheApiCallsRichHasNoVideoFile() {

        val link = json.decodeFromString(Post.serializer(), readFixture("post_content_link_youtube_shorts.json")).contentLinks.single()
        assertEquals("rich", link.type)
        assertEquals(emptyList(), link.videos)
        assertTrue(link.url.contains("youtube.com/shorts/"), link.url)
        assertTrue(link.title.orEmpty().isNotBlank(), "title")
        assertTrue(link.images.isNotEmpty(), "picture")
    }

    @Test
    fun theVideosOfALinkInAnyPhpShapeAreAList() {
        assertEquals(emptyList(), postWithLink("""{"url":"https://e.com"}""").contentLinks.single().videos, "absent")
        assertEquals(emptyList(), postWithLink("""{"url":"https://e.com","videos":[]}""").contentLinks.single().videos)
        assertEquals(emptyList(), postWithLink("""{"url":"https://e.com","videos":{}}""").contentLinks.single().videos)
        assertEquals(emptyList(), postWithLink("""{"url":"https://e.com","videos":null}""").contentLinks.single().videos)
        val gap = postWithLink("""{"url":"https://e.com","videos":{"1":{"url":"https://c/v.mp4"}}}""").contentLinks.single().videos
        assertEquals(listOf("https://c/v.mp4"), gap.map { it.url }, "a PHP list that lost its index 0")
    }

    @Test
    fun aVideoOfALinkThatCannotBeReadIsDroppedAndTheLinkSurvives() {
        val links = postWithLink("""{"url":"https://e.com","title":"T","videos":[{"nope":1},{"url":"https://c/v.mp4","width":640,"height":360}]}""").contentLinks
        val link = links.single()
        assertEquals("T", link.title)
        assertEquals(listOf("https://c/v.mp4"), link.videos.map { it.url })
    }
}
