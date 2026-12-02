package pl.hejtownik.core.repo

import io.ktor.client.call.save
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpSend
import io.ktor.client.plugins.plugin
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.encodedPath
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.HejtoApi
import pl.hejtownik.core.api.NoTokenSource
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.api.createHejtoHttpClient
import pl.hejtownik.core.model.Comment
import pl.hejtownik.core.model.Post
import pl.hejtownik.core.model.PostType
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LiveContentSmokeTest {

    private val hardFailures = mutableListOf<String>()
    private val notes = mutableListOf<String>()
    private val seenPosts = mutableListOf<Post>()

    @Test
    fun publicContentDecodesAgainstTheRealApi() {
        skipUnlessOptedIn()
        runBlocking { live { api -> publicContent(api) } }
    }

    @Test
    fun feedDecodesFiveDeepForTheTwoMainQueries() {
        skipUnlessOptedIn()
        runBlocking { live { api -> deepFeed(HejtoPostRepository(api)) } }
    }

    private fun skipUnlessOptedIn() {
        val enabled = System.getenv("HEJTO_LIVE") == "1"
        val inCi = System.getenv("CI").equals("true", ignoreCase = true)
        if (!enabled || inCi) {
            println("LiveContentSmokeTest skipped (needs HEJTO_LIVE=1; never in CI)")
            assumeTrue("live content smoke test is opt-in", false)
        }
    }

    private suspend fun live(scenario: suspend (HejtoApi) -> Unit) {
        val dumpDir = System.getenv("HEJTO_LIVE_DUMP_DIR")?.takeIf { it.isNotBlank() }?.let { File(it).apply { mkdirs() } }
        val violations = mutableListOf<String>()
        var requestNumber = 0

        val client = createHejtoHttpClient(OkHttp.create())
        client.plugin(HttpSend).intercept { request ->
            requestNumber++
            if (request.headers.contains(HttpHeaders.Authorization) || request.url.host != "api.hejto.pl") {
                violations += "${request.method.value} ${request.url.host}${request.url.encodedPath}"
            }
            val call = execute(request)
            if (dumpDir == null) return@intercept call
            val saved = call.save()
            val name = "%02d-%s.json".format(requestNumber, request.url.encodedPath.trim('/').replace('/', '_').ifEmpty { "root" })
            File(dumpDir, name).writeText(saved.response.bodyAsText())
            saved
        }
        val api = HejtoApi(client, NoTokenSource, userAgent = "Hejtownik/0.1.0 (JVM live smoke test)")
        try {
            scenario(api)
        } finally {
            client.close()
        }

        println("LIVE requests sent: $requestNumber (every one an unauthenticated GET to api.hejto.pl: ${violations.isEmpty()})")
        notes.forEach { println("LIVE note: $it") }
        assertTrue(violations.isEmpty(), "requests that were not unauthenticated calls to api.hejto.pl: $violations")
        assertTrue(hardFailures.isEmpty(), "live checks failed: $hardFailures")
    }

    private suspend fun deepFeed(posts: HejtoPostRepository) {
        val queries = listOf(
            "default" to FeedQuery(),
            "MostCommented/Week" to FeedQuery(sort = FeedSort.MostCommented, period = Period.Week),
        )
        for ((label, base) in queries) {
            val slugs = mutableSetOf<String>()
            for (number in 1..DEEP_PAGES) {
                step<Page<Post>>("feed $label page $number", verify = { page ->
                    assertEquals(number, page.page, "page number echoed")
                    assertTrue(page.items.isNotEmpty(), "page $number is empty")
                    page.items.forEach { checkPost(it) }
                    slugs += page.items.map { it.slug }
                }) { posts.feed(base.copy(page = number)) }
            }
            notes += "feed $label: ${slugs.size} distinct posts over $DEEP_PAGES pages"
        }
        notes += "posts seen: ${seenPosts.size}, with link previews: ${seenPosts.count { it.contentLinks.isNotEmpty() }}, with images: ${seenPosts.count { it.images.isNotEmpty() }}"
    }

    private suspend fun publicContent(api: HejtoApi) {
        val posts = HejtoPostRepository(api)
        val tags = HejtoTagRepository(api)
        val users = HejtoUserRepository(api)

        val newest = step("feed newest (default query)", verify = { page ->
            assertTrue(page.items.size in 1..5, "items=${page.items.size}")
            page.items.forEach { checkPost(it) }
        }) { posts.feed(FeedQuery(pageSize = 5)) }

        val mostCommented = step("feed MostCommented/Week", verify = { page ->
            assertTrue(page.items.size in 1..3, "items=${page.items.size}")
            page.items.forEach { checkPost(it) }
        }) { posts.feed(FeedQuery(sort = FeedSort.MostCommented, period = Period.Week, pageSize = 3)) }

        val seeds = newest?.items.orEmpty() + mostCommented?.items.orEmpty()
        val tag = seeds.flatMap { it.tags }.firstOrNull()?.name
        if (tag != null) {
            step("feed filtered by tag '$tag'", verify = { page ->
                assertTrue(page.items.isNotEmpty(), "the tag filter returned nothing")
                page.items.forEach { checkPost(it) }
                val tagged = page.items.count { p -> p.tags.any { it.name.equals(tag, ignoreCase = true) } }
                notes += "tag filter: $tagged of ${page.items.size} returned posts carry '$tag'"
            }) { posts.feed(FeedQuery(tags = listOf(tag), pageSize = 3)) }
        } else {
            notes += "no tag found in the first feed; tag-filter step skipped"
        }

        step("feed type=offer", verify = { page ->
            page.items.forEach { checkPost(it) }
            assertTrue(page.items.all { it.type == PostType.Offer }, "types=${page.items.map { it.type }}")
            notes += "offers returned: ${page.items.size}"
        }) { posts.feed(FeedQuery(types = listOf(PostType.Offer), pageSize = 2)) }

        val first = seeds.firstOrNull()
        if (first != null) {
            step("post('${first.slug.take(40)}')", verify = {
                checkPost(it)
                assertEquals(first.slug, it.slug)
                assertEquals(first.type, it.type)
            }) { posts.post(first.slug) }
        }

        val commented = seeds.firstOrNull { it.numComments > 0 }
        if (commented != null) {
            step("comments oldest-first of '${commented.slug.take(40)}' (numComments=${commented.numComments})", verify = { page ->
                assertTrue(page.items.isNotEmpty(), "numComments=${commented.numComments} but no comments came back")
                page.items.forEach { checkComment(it) }
                val replies = page.items.flatMap { it.replies }
                notes += "comments page: ${page.items.size} threads, ${replies.size} nested replies, " +
                    "${replies.count { it.parent != null }} of them with a parent uuid, pages=${page.pages}"
            }) { posts.comments(commented.slug, pageSize = 5) }
            step("comments most-liked-first", verify = { page -> page.items.forEach { checkComment(it) } }) {
                posts.comments(commented.slug, order = CommentOrder.MostLiked, pageSize = 3)
            }
        } else {
            notes += "no post with comments found; comment steps skipped"
        }

        val popular = step("tags (most used)", verify = { page ->
            assertTrue(page.items.size in 1..10, "items=${page.items.size}")
            assertTrue(page.items.all { it.name.isNotBlank() })
        }) { tags.tags(pageSize = 10) }
        step("tags search 'polity'", verify = { page -> assertTrue(page.items.size <= 5, "items=${page.items.size}") }) {
            tags.tags(query = "polity", pageSize = 5)
        }
        val firstTag = popular?.items?.firstOrNull()
        if (firstTag != null) {
            step("tag('${firstTag.name}')", verify = { assertEquals(firstTag.name, it.name) }) { tags.tag(firstTag.name) }
        }

        if (first != null) {
            step("user('${first.author.username}')", verify = {
                assertTrue(it.username.equals(first.author.username, ignoreCase = true), "username=${it.username}")
            }) { users.user(first.author.username) }

            val author = first.author.username
            step("feed users[]='$author'", verify = { page ->
                assertTrue(page.items.isNotEmpty(), "users[] returned nothing although '$author' wrote ${first.slug}")
                page.items.forEach { checkPost(it) }
                val theirs = page.items.count { it.author.username.equals(author, ignoreCase = true) }
                notes += "users[] filter: $theirs of ${page.items.size} returned posts are by '$author', the post it was taken from " +
                    "is ${if (page.items.any { it.slug == first.slug }) "" else "NOT "}among them"
                assertEquals(page.items.size, theirs, "users[] was ignored or loose: other authors came back")
            }) { posts.feed(FeedQuery(users = listOf(author), pageSize = 5)) }
        }

        notes += "posts seen: ${seenPosts.size}, with an author avatar: ${seenPosts.count { it.author.avatar != null }}, with a community: ${seenPosts.count { it.community != null }}"
        if (seenPosts.isNotEmpty() && seenPosts.none { it.author.avatar != null }) {
            hardFailures += "no live post author has an avatar: the lenient avatar block may be hiding real data"
        }
    }

    private suspend fun <T : Any> step(
        label: String,
        informational: Boolean = false,
        verify: (T) -> Unit = {},
        call: suspend () -> ApiResult<T>,
    ): T? {
        delay(PAUSE_MS)
        val failure: String? = when (val result = call()) {
            is ApiResult.Err -> describe(result.error)
            is ApiResult.Ok -> try {
                verify(result.value)
                println("LIVE ok    $label")
                return result.value
            } catch (e: AssertionError) {
                "check failed: ${e.message}"
            }
        }
        println("LIVE ${if (informational) "INFO" else "FAIL"}  $label -> $failure")
        if (!informational) hardFailures += "$label -> $failure"
        return null
    }

    private fun describe(error: ApiError): String = when (error) {
        is ApiError.Decoding -> "Decoding(path=${error.path}, detail=${error.detail})"
        is ApiError.Network -> "Network(${error.cause::class.simpleName})"
        else -> error.toString()
    }

    private fun checkPost(post: Post) {
        seenPosts += post
        assertTrue(post.slug.isNotBlank() && post.uuid.isNotBlank(), "ids")
        assertTrue(post.author.username.isNotBlank(), "author of ${post.slug}")
        assertTrue(post.type != PostType.Unknown, "unknown post type for ${post.slug}")
    }

    private fun checkComment(comment: Comment) {
        assertTrue(comment.uuid.isNotBlank() && comment.author.username.isNotBlank(), "comment ids")
        comment.replies.forEach { checkComment(it) }
    }

    private companion object {
        const val PAUSE_MS = 1_100L

        const val DEEP_PAGES = 5
    }
}
