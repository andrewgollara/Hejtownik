package pl.hejtownik.core.repo

import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import kotlinx.coroutines.test.runTest
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.HejtoJson
import pl.hejtownik.core.api.RefreshOutcome
import pl.hejtownik.core.api.apiOver
import pl.hejtownik.core.api.jsonHeaders
import pl.hejtownik.core.model.CommunityRef
import pl.hejtownik.core.model.ImageRef
import pl.hejtownik.core.model.Post
import pl.hejtownik.core.model.PostType
import pl.hejtownik.core.model.PostVideo
import pl.hejtownik.core.model.UserSummary
import pl.hejtownik.core.testing.FakeTokenSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.time.Instant

class PostRepositoryOwnContentTest {

    private fun json(text: String) = HejtoJson.default.parseToJsonElement(text)

    private fun post(
        type: PostType = PostType.Discussion,
        images: List<ImageRef> = emptyList(),
        community: CommunityRef? = CommunityRef("Hyde Park", "hydepark"),
        video: PostVideo? = null,
        nsfw: Boolean = false,
        link: String? = null,
    ) = Post(
        slug = "s-1", uuid = "u-1", type = type, images = images, community = community, video = video, nsfw = nsfw, link = link,
        author = UserSummary("me"), createdAt = Instant.fromEpochSeconds(0),
    )

    @Test
    fun editPostPutsTheFormBodyOfThePostToItsPath() = runTest {
        val h = apiOver(loggedIn()) { noContent() }
        val edit = NewPost.Discussion(community = "hydepark", content = "Poprawiony #tekst", imageUuids = listOf("i-1"), nsfw = true)

        val result = HejtoPostRepository(h.api).editPost("s-1", edit)

        assertEquals(ApiResult.Ok(Unit), result)
        val request = h.requests.single()
        assertEquals(HttpMethod.Put, request.method)
        assertEquals("/posts/s-1", request.url.encodedPath)
        assertEquals(BEARER, request.headers[HttpHeaders.Authorization])
        assertEquals(
            json("""{"type":"discussion","content":"Poprawiony #tekst","community":"hydepark","tags":[],"images":[{"uuid":"i-1","position":1}],"nsfw":true}"""),
            request.bodyJson(),
        )
    }

    @Test
    fun editPostNeedsALoginSendsNothingForABlankSlugOrBlankDiscussionText() = runTest {
        val edit = NewPost.Discussion(community = "hydepark", content = "x")
        val out = apiOver(FakeTokenSource(token = null)) { noContent() }
        assertEquals(ApiResult.Err(ApiError.Unauthorized), HejtoPostRepository(out.api).editPost("s", edit))
        assertEquals(0, out.requests.size)

        val h = apiOver(loggedIn()) { noContent() }
        val repo = HejtoPostRepository(h.api)
        assertEquals(ApiResult.Err(ApiError.Validation("request path rejected")), repo.editPost(" ", edit))
        assertIs<ApiError.Validation>(assertIs<ApiResult.Err>(repo.editPost("s", NewPost.Discussion("hydepark", "   "))).error)
        assertEquals(0, h.requests.size)
    }

    @Test
    fun editPostMapsRefusalsToTheirErrorsAndNeverEndsASession() = runTest {
        val statuses = mapOf(
            HttpStatusCode.Forbidden to ApiError.Forbidden,
            HttpStatusCode.NotFound to ApiError.NotFound,
            HttpStatusCode.Locked to ApiError.Locked,
        )
        for ((status, error) in statuses) {
            val h = apiOver(loggedIn()) { respond("""{"message":"x"}""", status, jsonHeaders) }
            assertEquals(error, assertIs<ApiResult.Err>(HejtoPostRepository(h.api).editPost("s", NewPost.Discussion("c", "x"))).error, "$status")
            assertEquals(1, h.requests.size, "$status: one request, no retry")
        }
        val bad = apiOver(loggedIn()) { respond("""{"message":"Validation Failed","errors":{"content":["Za długi"]}}""", HttpStatusCode.BadRequest, jsonHeaders) }
        val validation = assertIs<ApiError.Validation>(assertIs<ApiResult.Err>(HejtoPostRepository(bad.api).editPost("s", NewPost.Discussion("c", "x"))).error)
        assertEquals(listOf("Za długi"), validation.fields["content"])

        val gone = apiOver(FakeTokenSource("T", RefreshOutcome.LoggedOut)) { respond("", HttpStatusCode.Unauthorized) }
        assertEquals(ApiResult.Err(ApiError.Unauthorized), HejtoPostRepository(gone.api).editPost("s", NewPost.Discussion("c", "x")))
    }

    @Test
    fun aDiscussionBecomesAnEditableWithItsImagesInOrderAndItsOtherFieldsKept() {
        val images = listOf(ImageRef(uuid = "b", position = 2), ImageRef(uuid = "a", position = 1))
        val edit = post(images = images, nsfw = true).asEditable(content = "nowy tekst")
        assertEquals(NewPost.Discussion("hydepark", "nowy tekst", listOf("a", "b"), nsfw = true), edit)
    }

    @Test
    fun aLinkPostKeepsItsAddressAndTakesANewTitle() {
        val edit = post(type = PostType.Link, link = "https://a.pl/x").asEditable(content = "opis", title = "Nowy tytuł")
        assertEquals(NewPost.Link("hydepark", "Nowy tytuł", "https://a.pl/x", "opis"), edit)
    }

    @Test
    fun whatTheAppCannotRewriteSafelyIsNotEditable() {
        assertNull(post(type = PostType.Offer).asEditable("x"), "an offer has price fields the form does not carry")
        assertNull(post(type = PostType.Article).asEditable("x"))
        assertNull(post(type = PostType.Unknown).asEditable("x"))
        assertNull(post(community = null).asEditable("x"), "the body needs the community")
        assertNull(post(images = listOf(ImageRef(uuid = null))).asEditable("x"), "a picture that cannot be named would be lost")
        assertNull(post(video = PostVideo()).asEditable("x"), "an uploaded video would be lost")
        assertNull(post(type = PostType.Link, link = null).asEditable("x", "T"))
    }

    @Test
    fun editCommentPutsContentImagesAndParentToTheCommentPath() = runTest {
        val h = apiOver(loggedIn()) { noContent() }

        val result = HejtoPostRepository(h.api).editComment("s-1", "c-9", "poprawiony", parent = "c-1", imageUuids = listOf("i-1", "i-2"))

        assertEquals(ApiResult.Ok(Unit), result)
        val request = h.requests.single()
        assertEquals(HttpMethod.Put, request.method)
        assertEquals("/posts/s-1/comments/c-9", request.url.encodedPath)
        assertEquals(BEARER, request.headers[HttpHeaders.Authorization])
        assertEquals(
            json("""{"content":"poprawiony","images":[{"uuid":"i-1","position":1},{"uuid":"i-2","position":2}],"parent":"c-1"}"""),
            request.bodyJson(),
        )
    }

    @Test
    fun editCommentWithoutParentOrImagesSendsOnlyTheContent() = runTest {
        val h = apiOver(loggedIn()) { noContent() }
        HejtoPostRepository(h.api).editComment("s", "c", "tekst")
        assertEquals(json("""{"content":"tekst"}"""), h.requests.single().bodyJson())
    }

    @Test
    fun editCommentCanClearAllPicturesWhenAskedTo() = runTest {
        val h = apiOver(loggedIn()) { noContent() }
        HejtoPostRepository(h.api).editComment("s", "c", "tekst", imageUuids = emptyList(), replaceImages = true)
        assertEquals(json("""{"content":"tekst","images":[]}"""), h.requests.single().bodyJson())
    }

    @Test
    fun editCommentWithPicturesAcceptsBlankText() = runTest {
        val h = apiOver(loggedIn()) { noContent() }
        val result = HejtoPostRepository(h.api).editComment("s", "c", "  ", imageUuids = listOf("i-1"), replaceImages = true)
        assertEquals(ApiResult.Ok(Unit), result)
        assertEquals(1, h.requests.size)
    }

    @Test
    fun editCommentRefusesBlankTextBlankIdsAndAGuest() = runTest {
        val h = apiOver(loggedIn()) { noContent() }
        val repo = HejtoPostRepository(h.api)
        assertIs<ApiError.Validation>(assertIs<ApiResult.Err>(repo.editComment("s", "c", "  ")).error)
        assertEquals(ApiResult.Err(ApiError.Validation("request path rejected")), repo.editComment("s", " ", "x"))
        assertEquals(0, h.requests.size)
        val out = apiOver(FakeTokenSource(token = null)) { noContent() }
        assertEquals(ApiResult.Err(ApiError.Unauthorized), HejtoPostRepository(out.api).editComment("s", "c", "x"))
        assertEquals(0, out.requests.size)
    }

    @Test
    fun deletePostAndCommentAreBodylessDeletesWithABearer() = runTest {
        val h = apiOver(loggedIn()) { noContent() }
        val repo = HejtoPostRepository(h.api)

        assertEquals(ApiResult.Ok(Unit), repo.deletePost("s-1"))
        assertEquals(ApiResult.Ok(Unit), repo.deleteComment("s-1", "c-9"))

        assertEquals(listOf(HttpMethod.Delete to "/posts/s-1", HttpMethod.Delete to "/posts/s-1/comments/c-9"), h.requests.map { it.method to it.url.encodedPath })
        for (request in h.requests) {
            assertEquals(BEARER, request.headers[HttpHeaders.Authorization])
            assertEquals("", request.url.encodedQuery, "never ?hard=true: that is the admin purge")
            assertIs<OutgoingContent.NoContent>(request.body)
        }
    }

    @Test
    fun deleteRefusalsAreValuesAndNothingIsSentWithoutALoginOrAnId() = runTest {
        for ((status, error) in mapOf(HttpStatusCode.Forbidden to ApiError.Forbidden, HttpStatusCode.NotFound to ApiError.NotFound)) {
            val h = apiOver(loggedIn()) { respond("""{"message":"x"}""", status, jsonHeaders) }
            assertEquals(error, assertIs<ApiResult.Err>(HejtoPostRepository(h.api).deletePost("s")).error)
            assertEquals(error, assertIs<ApiResult.Err>(HejtoPostRepository(h.api).deleteComment("s", "c")).error)
        }
        val out = apiOver(FakeTokenSource(token = null)) { noContent() }
        assertEquals(ApiResult.Err(ApiError.Unauthorized), HejtoPostRepository(out.api).deletePost("s"))
        assertEquals(0, out.requests.size)
        val h = apiOver(loggedIn()) { noContent() }
        assertEquals(ApiResult.Err(ApiError.Validation("request path rejected")), HejtoPostRepository(h.api).deleteComment("s", ""))
        assertEquals(0, h.requests.size)
    }
}
