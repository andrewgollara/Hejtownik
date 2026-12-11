package pl.hejtownik.core.repo

import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.HejtoJson
import pl.hejtownik.core.api.RefreshOutcome
import pl.hejtownik.core.api.apiOver
import pl.hejtownik.core.api.jsonHeaders
import pl.hejtownik.core.model.UploadedImage
import pl.hejtownik.core.testing.FakeTokenSource
import pl.hejtownik.core.testing.readFixture
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class PostRepositoryWriteTest {

    private class WriteCase(val name: String, val method: HttpMethod, val path: String, val call: suspend (PostRepository) -> ApiResult<Unit>)

    private val cases = listOf(
        WriteCase("like", HttpMethod.Post, "/posts/s-1/likes") { it.like("s-1") },
        WriteCase("unlike", HttpMethod.Delete, "/posts/s-1/likes") { it.unlike("s-1") },
        WriteCase("favorite", HttpMethod.Post, "/posts/s-1/favorites") { it.favorite("s-1") },
        WriteCase("unfavorite", HttpMethod.Delete, "/posts/s-1/favorites") { it.unfavorite("s-1") },
        WriteCase("follow", HttpMethod.Post, "/posts/s-1/follows") { it.follow("s-1") },
        WriteCase("unfollow", HttpMethod.Delete, "/posts/s-1/follows") { it.unfollow("s-1") },
        WriteCase("likeComment", HttpMethod.Post, "/posts/s-1/comments/c-9/likes") { it.likeComment("s-1", "c-9") },
        WriteCase("unlikeComment", HttpMethod.Delete, "/posts/s-1/comments/c-9/likes") { it.unlikeComment("s-1", "c-9") },
    )

    private fun json(text: String): JsonElement = HejtoJson.default.parseToJsonElement(text)

    @Test
    fun everySimpleWriteSendsTheRightMethodAndPathWithABearerAndNoBody() = runTest {
        for (case in cases) {
            val h = apiOver(loggedIn()) { if (case.method == HttpMethod.Delete) noContent() else created() }

            val result = case.call(HejtoPostRepository(h.api))

            assertEquals(ApiResult.Ok(Unit), result, case.name)
            val request = h.requests.single()
            assertEquals(case.method, request.method, case.name)
            assertEquals(case.path, request.url.encodedPath, case.name)
            assertEquals("", request.url.encodedQuery, case.name)
            assertEquals(BEARER, request.headers[HttpHeaders.Authorization], case.name)
            assertIs<OutgoingContent.NoContent>(request.body, "${case.name}: no body")
        }
    }

    @Test
    fun aSimpleWriteBodyIsIgnoredWhateverTheServerReturns() = runTest {

        val h = apiOver(loggedIn()) { respond("""{"anything":true}""", HttpStatusCode.Created, jsonHeaders) }
        assertEquals(ApiResult.Ok(Unit), HejtoPostRepository(h.api).like("s"))
    }

    @Test
    fun everySimpleWriteNeedsALoginAndSendsNothingWithoutOne() = runTest {
        for (case in cases) {
            val h = apiOver(FakeTokenSource(token = null)) { created() }
            val result = case.call(HejtoPostRepository(h.api))
            assertEquals(ApiResult.Err(ApiError.Unauthorized), result, case.name)
            assertEquals(0, h.requests.size, "${case.name}: nothing sent")
        }
    }

    @Test
    fun aRejectedTokenThatCannotBeRefreshedIsUnauthorized() = runTest {
        val h = apiOver(FakeTokenSource("T", RefreshOutcome.LoggedOut)) { respond("", HttpStatusCode.Unauthorized) }
        assertEquals(ApiResult.Err(ApiError.Unauthorized), HejtoPostRepository(h.api).like("s"))
        assertEquals(1, h.requests.size)
    }

    @Test
    fun errorStatusesMapToTheirApiErrors() = runTest {
        val statuses = mapOf(
            HttpStatusCode.NotFound to ApiError.NotFound,
            HttpStatusCode.Conflict to ApiError.Conflict,
            HttpStatusCode.Forbidden to ApiError.Forbidden,
        )
        for ((status, error) in statuses) {
            val h = apiOver(loggedIn()) { respond("""{"message":"x"}""", status, jsonHeaders) }
            val result = assertIs<ApiResult.Err>(HejtoPostRepository(h.api).like("s"), "$status")
            assertEquals(error, result.error, "$status")

            assertEquals(if (status == HttpStatusCode.Forbidden) "x" else null, result.detail, "$status")
        }
    }

    @Test
    fun aMissingPostIsNotFoundWithTheRecordedBody() = runTest {
        val h = apiOver(loggedIn()) { respond(readFixture("error_404_message.json"), HttpStatusCode.NotFound, jsonHeaders) }
        assertEquals(ApiResult.Err(ApiError.NotFound), HejtoPostRepository(h.api).favorite("nope"))
    }

    @Test
    fun slugsAndUuidsAreEncodedAsSingleSegmentsAndBlanksNeverReachTheWire() = runTest {
        val h = apiOver(loggedIn()) { created() }
        val repo = HejtoPostRepository(h.api)

        repo.likeComment("a/b", "c d")
        assertEquals("/posts/a%2Fb/comments/c%20d/likes", h.requests.single().url.encodedPath)

        for (call in listOf<suspend () -> ApiResult<Unit>>({ repo.like("") }, { repo.unlike(" ") }, { repo.likeComment("s", "") }, { repo.unlikeComment("", "c") })) {
            assertEquals(ApiResult.Err(ApiError.Validation("request path rejected")), call())
        }
        assertEquals(1, h.requests.size, "only the first call was sent")
    }

    @Test
    fun createCommentPostsTheContentToTheCommentsOfThePost() = runTest {
        val h = apiOver(loggedIn()) { created() }

        val result = HejtoPostRepository(h.api).createComment("s-1", "Hello [@bob](/uzytkownik/bob)")

        assertEquals(ApiResult.Ok(Unit), result)
        val request = h.requests.single()
        assertEquals(HttpMethod.Post, request.method)
        assertEquals("/posts/s-1/comments", request.url.encodedPath)
        assertEquals(BEARER, request.headers[HttpHeaders.Authorization])
        assertEquals(ContentType.Application.Json, request.body.contentType?.withoutParameters())
        assertEquals(json("""{"content":"Hello [@bob](/uzytkownik/bob)"}"""), request.bodyJson())
    }

    @Test
    fun createCommentWithAParentSendsTheParentUuid() = runTest {
        val h = apiOver(loggedIn()) { created() }
        HejtoPostRepository(h.api).createComment("s-1", "a reply", parent = "c-1")
        assertEquals(json("""{"content":"a reply","parent":"c-1"}"""), h.requests.single().bodyJson())
    }

    @Test
    fun createCommentNumbersTheImagesInTheOrderGiven() = runTest {
        val h = apiOver(loggedIn()) { created() }
        HejtoPostRepository(h.api).createComment("s-1", "pics", imageUuids = listOf("i-1", "i-2"))
        assertEquals(
            json("""{"content":"pics","images":[{"uuid":"i-1","position":1},{"uuid":"i-2","position":2}]}"""),
            h.requests.single().bodyJson(),
        )
    }

    @Test
    fun createCommentKeepsTheTextExactlyAsTyped() = runTest {
        val h = apiOver(loggedIn()) { created() }
        val text = "  zażółć \"gęślą\"\n\njaźń \\ \\#tag  "
        HejtoPostRepository(h.api).createComment("s", text)
        assertEquals(text, h.requests.single().bodyJson().jsonObject["content"]?.jsonPrimitive?.content)
    }

    @Test
    fun createCommentSurfacesValidationErrorsFromTheServer() = runTest {
        val h = apiOver(loggedIn()) { respond(readFixture("error_400_rfc7807.json"), HttpStatusCode.BadRequest, jsonHeaders) }
        assertIs<ApiError.Validation>(assertIs<ApiResult.Err>(HejtoPostRepository(h.api).createComment("s", "")).error)
    }

    @Test
    fun createCommentNeedsALoginAndARealPost() = runTest {
        val loggedOut = apiOver(FakeTokenSource(token = null)) { created() }
        assertEquals(ApiResult.Err(ApiError.Unauthorized), HejtoPostRepository(loggedOut.api).createComment("s", "x"))
        assertEquals(0, loggedOut.requests.size)

        val blankSlug = apiOver(loggedIn()) { created() }
        assertEquals(ApiResult.Err(ApiError.Validation("request path rejected")), HejtoPostRepository(blankSlug.api).createComment(" ", "x"))
        assertEquals(0, blankSlug.requests.size)
    }

    @Test
    fun aDiscussionPostSendsTypeCommunityContentTagsImagesAndNsfw() = runTest {
        val h = apiOver(loggedIn()) { created() }

        val result = HejtoPostRepository(h.api).createPost(NewPost.Discussion(community = "hydepark", content = "Hello #hejtownik"))

        assertEquals(ApiResult.Ok(Unit), result)
        val request = h.requests.single()
        assertEquals(HttpMethod.Post, request.method)
        assertEquals("/posts", request.url.encodedPath)
        assertEquals(BEARER, request.headers[HttpHeaders.Authorization])
        assertEquals(
            json("""{"type":"discussion","content":"Hello #hejtownik","community":"hydepark","tags":[],"images":[],"nsfw":false}"""),
            request.bodyJson(),
        )
    }

    @Test
    fun aDiscussionPostCarriesImagesInOrderStartingAtOneAndTheNsfwFlag() = runTest {
        val h = apiOver(loggedIn()) { created() }
        HejtoPostRepository(h.api).createPost(NewPost.Discussion(community = "memy", content = "c", imageUuids = listOf("i-1", "i-2"), nsfw = true))
        assertEquals(
            json(
                """{"type":"discussion","content":"c","community":"memy","tags":[],"images":[{"uuid":"i-1","position":1},{"uuid":"i-2","position":2}],"nsfw":true}""",
            ),
            h.requests.single().bodyJson(),
        )
    }

    @Test
    fun aDiscussionWithAPollSendsItAsTitleAndOptionTitles() = runTest {
        val h = apiOver(loggedIn()) { created() }
        val poll = NewPoll(title = "  Kawa czy herbata?  ", options = listOf("Kawa", " Herbata ", "Woda"))

        val result = HejtoPostRepository(h.api).createPost(NewPost.Discussion(community = "hydepark", content = "Pytanie", poll = poll))

        assertEquals(ApiResult.Ok(Unit), result)
        assertEquals(
            json(
                """{"type":"discussion","content":"Pytanie","community":"hydepark","tags":[],"images":[],"nsfw":false,"poll":{"title":"Kawa czy herbata?","options":[{"title":"Kawa"},{"title":"Herbata"},{"title":"Woda"}]}}""",
            ),
            h.requests.single().bodyJson(),
        )
    }

    @Test
    fun aPostWithoutAPollHasNoPollField() = runTest {
        val h = apiOver(loggedIn()) { created() }
        HejtoPostRepository(h.api).createPost(NewPost.Discussion(community = "hydepark", content = "x"))
        assertEquals(null, h.requests.single().bodyJson().jsonObject["poll"])
    }

    @Test
    fun aPollThatCannotBeSentIsNeverSentAndNamesThePollField() = runTest {
        val bad = listOf(
            NewPoll("", listOf("a", "b")),
            NewPoll("q", listOf("a")),
            NewPoll("q", listOf("a", " ")),
            NewPoll("q", List(11) { "o$it" }),
            NewPoll("q", listOf("a", "A")),
            NewPoll("x".repeat(192), listOf("a", "b")),
            NewPoll("q", listOf("a", "b".repeat(192))),
        )
        for (poll in bad) {
            val h = apiOver(loggedIn()) { created() }
            val error = assertIs<ApiResult.Err>(HejtoPostRepository(h.api).createPost(NewPost.Discussion("hydepark", "x", poll = poll))).error
            assertEquals(setOf("poll"), assertIs<ApiError.Validation>(error).fields.keys, "$poll")
            assertEquals(0, h.requests.size, "$poll")
        }
    }

    @Test
    fun theLimitsOfAPollAreAcceptedAtTheirEdges() {
        assertEquals(null, NewPoll("x".repeat(191), listOf("a".repeat(191), "b")).problem())
        assertEquals(null, NewPoll("q", List(10) { "o$it" }).problem())
        assertEquals(PollProblem.TooFewOptions, NewPoll("q", listOf("a")).problem())
        assertEquals(PollProblem.OptionsRepeat, NewPoll("q", listOf("a", " a ")).problem())
    }

    @Test
    fun theTextsOfAPollAreCleanedInOnePlaceForTheChecksAndTheBody() = runTest {
        assertEquals(PollProblem.OptionEmpty, NewPoll("q", listOf("a", "\u200B")).problem())
        assertEquals(PollProblem.OptionEmpty, NewPoll("q", listOf("a", " \u202E\u0007\r ")).problem())
        assertEquals(PollProblem.OptionsRepeat, NewPoll("q", listOf("a", "a\u200B")).problem())
        assertEquals(PollProblem.OptionsRepeat, NewPoll("q", listOf("a", "A\u2060")).problem())
        assertEquals(PollProblem.QuestionEmpty, NewPoll("\uFEFF\u200B", listOf("a", "b")).problem())
        assertEquals(null, NewPoll("q", listOf("a".repeat(190) + "\u200B\u200B", "b")).problem(), "invisible characters do not count towards the limit")
        assertEquals("ab c", NewPoll.cleanText("\u202Ea\u200Bb\r\nc\u0000"))
        assertEquals("a b", NewPoll.cleanText("a\tb"))

        val h = apiOver(loggedIn()) { created() }
        val dirty = NewPoll(title = "\u202E Kawa\u200B czy\r herbata?\u0007 ", options = listOf("Ka\u200Bwa", " \u2066Herbata\u2069", "Wo\u0000da"))
        HejtoPostRepository(h.api).createPost(NewPost.Discussion(community = "hydepark", content = "x", poll = dirty))
        assertEquals(
            json(
                """{"type":"discussion","content":"x","community":"hydepark","tags":[],"images":[],"nsfw":false,"poll":{"title":"Kawa czy  herbata?","options":[{"title":"Kawa"},{"title":"Herbata"},{"title":"Woda"}]}}""",
            ),
            h.requests.single().bodyJson(),
        )
    }

    @Test
    fun aPollTextIsNeverCutInsideASurrogatePair() {
        val pair = "\uD83D\uDE00"
        assertEquals("a", NewPoll.cut("a$pair", 2))
        assertEquals("a$pair", NewPoll.cut("a$pair", 3))
        assertEquals("abc", NewPoll.cut("abc", 5))
    }

    @Test
    fun anEditNeverSendsAPoll() = runTest {
        val h = apiOver(loggedIn()) { respond("", HttpStatusCode.NoContent) }
        HejtoPostRepository(h.api).editPost("moj-wpis", NewPost.Discussion("hydepark", "x", poll = NewPoll("q", listOf("a", "b"))))
        assertEquals(null, h.requests.single().bodyJson().jsonObject["poll"])
    }

    @Test
    fun aLinkPostSendsTitleLinkAndDescriptionAsContent() = runTest {
        val h = apiOver(loggedIn()) { created() }

        HejtoPostRepository(h.api).createPost(
            NewPost.Link(community = "technologia", title = "Nowy Kotlin", link = "https://kotlinlang.org/", content = "Opis znaleziska", imageUuids = listOf("cover")),
        )

        assertEquals(
            json(
                """{"type":"link","title":"Nowy Kotlin","link":"https://kotlinlang.org/","content":"Opis znaleziska","community":"technologia","tags":[],"images":[{"uuid":"cover","position":1}],"nsfw":false}""",
            ),
            h.requests.single().bodyJson(),
        )
    }

    @Test
    fun theSentValuesAreTrimmedAndTheOldVideoFieldIsGone() = runTest {
        val h = apiOver(loggedIn()) { created() }
        HejtoPostRepository(h.api).createPost(NewPost.Link(community = " memy ", title = "  T  ", link = " https://a.pl ", content = "  d "))
        val body = h.requests.single().bodyJson().jsonObject
        assertEquals("memy", body.getValue("community").jsonPrimitive.content)
        assertEquals("T", body.getValue("title").jsonPrimitive.content)
        assertEquals("https://a.pl", body.getValue("link").jsonPrimitive.content)
        assertEquals("d", body.getValue("content").jsonPrimitive.content)
        assertEquals(null, body["video"], "the web client sends a video only when there is one (an uploaded video's uuid)")
    }

    @Test
    fun aPostWithoutACommunityIsNeverSentAndSaysWhichFieldIsMissing() = runTest {
        val h = apiOver(loggedIn()) { created() }
        val error = assertIs<ApiResult.Err>(HejtoPostRepository(h.api).createPost(NewPost.Discussion(community = "  ", content = "x"))).error
        assertEquals(0, h.requests.size)
        assertEquals(setOf("community"), assertIs<ApiError.Validation>(error).fields.keys)
    }

    @Test
    fun aRefusedPostKeepsTheServersFieldMessages() = runTest {
        val refusal = """{"message":"Validation Failed","errors":{"community":["Społeczność jest wymagana"],"title":["Za krótki"]}}"""
        val h = apiOver(loggedIn()) { respond(refusal, HttpStatusCode.UnprocessableEntity, jsonHeaders) }

        val error = assertIs<ApiError.Validation>(assertIs<ApiResult.Err>(HejtoPostRepository(h.api).createPost(NewPost.Discussion("hydepark", "x"))).error)

        assertEquals("Validation Failed", error.detail)
        assertEquals(mapOf("community" to listOf("Społeczność jest wymagana"), "title" to listOf("Za krótki")), error.fields)
    }

    @Test
    fun aPostRefusedOverVideoIsSentOnceMoreWithAnEmptyVideo() = runTest {
        var answers = 0
        val h = apiOver(loggedIn()) {
            if (answers++ == 0) respond("""{"message":"Validation Failed","errors":{"video":["This value should not be null."]}}""", HttpStatusCode.UnprocessableEntity, jsonHeaders) else created()
        }

        val result = HejtoPostRepository(h.api).createPost(NewPost.Discussion(community = "hydepark", content = "x"))

        assertEquals(ApiResult.Ok(Unit), result)
        assertEquals(2, h.requests.size)
        assertEquals(null, h.requests[0].bodyJson().jsonObject["video"], "the first attempt has no video")
        assertEquals(
            json("""{"type":"discussion","content":"x","community":"hydepark","tags":[],"images":[],"nsfw":false,"video":""}"""),
            h.requests[1].bodyJson(),
        )
    }

    @Test
    fun theVideoRetryHappensOnceAndOnlyForVideo() = runTest {
        val stillRefused = apiOver(loggedIn()) {
            respond("""{"errors":{"video":["still"]}}""", HttpStatusCode.UnprocessableEntity, jsonHeaders)
        }
        val error = assertIs<ApiError.Validation>(assertIs<ApiResult.Err>(HejtoPostRepository(stillRefused.api).createPost(NewPost.Discussion("hydepark", "x"))).error)
        assertEquals(2, stillRefused.requests.size, "one retry, never a third try")
        assertEquals(setOf("video"), error.fields.keys)

        val other = apiOver(loggedIn()) {
            respond("""{"errors":{"community":["Zła"]}}""", HttpStatusCode.UnprocessableEntity, jsonHeaders)
        }
        HejtoPostRepository(other.api).createPost(NewPost.Discussion("hydepark", "x"))
        assertEquals(1, other.requests.size, "a refusal about another field is not retried")

        val serverError = apiOver(loggedIn()) { respond("", HttpStatusCode.InternalServerError) }
        HejtoPostRepository(serverError.api).createPost(NewPost.Discussion("hydepark", "x"))
        assertEquals(1, serverError.requests.size)
    }

    @Test
    fun createPostNeedsALoginAndMapsErrors() = runTest {
        val post = NewPost.Discussion(community = "hydepark", content = "x")
        val loggedOut = apiOver(FakeTokenSource(token = null)) { created() }
        assertEquals(ApiResult.Err(ApiError.Unauthorized), HejtoPostRepository(loggedOut.api).createPost(post))
        assertEquals(0, loggedOut.requests.size)

        val bad = apiOver(loggedIn()) { respond(readFixture("error_400_rfc7807.json"), HttpStatusCode.BadRequest, jsonHeaders) }
        assertIs<ApiError.Validation>(assertIs<ApiResult.Err>(HejtoPostRepository(bad.api).createPost(post)).error)

        val limited = apiOver(loggedIn()) { respond("", HttpStatusCode.TooManyRequests) }
        assertIs<ApiError.RateLimited>(assertIs<ApiResult.Err>(HejtoPostRepository(limited.api).createPost(post)).error)
        assertEquals(3, limited.requests.size)
    }

    private val uploadResponse = """{"uuid":"img-1","type":"image","urls":{"250x250":"https://cdn.example/250.png","1200x900":"https://cdn.example/1200.png"}}"""

    @Test
    fun uploadImagePostsMultipartToUploadsWithTheTarget() = runTest {
        val h = apiOver(loggedIn()) { respond(uploadResponse, HttpStatusCode.Created, jsonHeaders) }
        val bytes = "PNG-BYTES-0123".encodeToByteArray()

        val result = HejtoPostRepository(h.api).uploadImage(bytes, "photo.png", "image/png")

        val image: UploadedImage = assertIs<ApiResult.Ok<UploadedImage>>(result).value
        assertEquals("img-1", image.uuid)
        assertEquals("https://cdn.example/1200.png", image.urls["1200x900"])
        val request = h.requests.single()
        assertEquals(HttpMethod.Post, request.method)
        assertEquals("/uploads", request.url.encodedPath)
        assertEquals("post", request.url.parameters["target"])
        assertEquals(BEARER, request.headers[HttpHeaders.Authorization])
        assertEquals(ContentType.MultiPart.FormData, request.body.contentType?.withoutParameters())
        val text = request.body.toByteArray().decodeToString()
        assertTrue("name=\"image\"" in text, text)
        assertTrue("filename=\"photo.png\"" in text, text)
        assertTrue("Content-Type: image/png" in text, text)
        assertTrue("PNG-BYTES-0123" in text, text)
    }

    @Test
    fun uploadImageForACommentUsesTheCommentTarget() = runTest {
        val h = apiOver(loggedIn()) { respond(uploadResponse, HttpStatusCode.Created, jsonHeaders) }
        HejtoPostRepository(h.api).uploadImage(ByteArray(3) { 1 }, "a.jpg", "image/jpeg", UploadTarget.Comment)
        assertEquals("post_comment", h.requests.single().url.parameters["target"])
    }

    @Test
    fun uploadImageForAMessageUsesTheAttachmentTarget() = runTest {
        val h = apiOver(loggedIn()) { respond(uploadResponse, HttpStatusCode.Created, jsonHeaders) }
        HejtoPostRepository(h.api).uploadImage(ByteArray(3) { 1 }, "a.jpg", "image/jpeg", UploadTarget.Attachment)
        assertEquals("attachment", h.requests.single().url.parameters["target"])
    }

    @Test
    fun uploadImageRefusesWhatIsNotAnImageBeforeSendingAnything() = runTest {
        val h = apiOver(loggedIn()) { respond(uploadResponse, HttpStatusCode.Created, jsonHeaders) }
        val repo = HejtoPostRepository(h.api)

        for (result in listOf(
            repo.uploadImage(ByteArray(0), "a.png", "image/png"),
            repo.uploadImage(ByteArray(1), "a.txt", "text/plain"),
            repo.uploadImage(ByteArray(1), "a.png", "not a mime type"),
            repo.uploadImage(ByteArray(1), "a.png", ""),
        )) {
            assertIs<ApiError.Validation>(assertIs<ApiResult.Err>(result).error)
        }
        assertEquals(0, h.requests.size)
    }

    @Test
    fun uploadImageNeedsALoginAndKeepsTheServersErrors() = runTest {
        val loggedOut = apiOver(FakeTokenSource(token = null)) { respond(uploadResponse, HttpStatusCode.Created, jsonHeaders) }
        assertEquals(ApiResult.Err(ApiError.Unauthorized), HejtoPostRepository(loggedOut.api).uploadImage(ByteArray(1), "a.png", "image/png"))
        assertEquals(0, loggedOut.requests.size)

        val bad = apiOver(loggedIn()) { respond(readFixture("error_400_rfc7807.json"), HttpStatusCode.BadRequest, jsonHeaders) }
        assertIs<ApiError.Validation>(assertIs<ApiResult.Err>(HejtoPostRepository(bad.api).uploadImage(ByteArray(1), "a.png", "image/png")).error)
    }

    @Test
    fun uploadImageResponseWithoutUuidIsADecodingErrorNotAnException() = runTest {
        val h = apiOver(loggedIn()) { respond("""{"type":"image"}""", HttpStatusCode.Created, jsonHeaders) }
        val error = assertIs<ApiResult.Err>(HejtoPostRepository(h.api).uploadImage(ByteArray(1), "a.png", "image/png")).error
        assertIs<ApiError.Decoding>(error)
    }
}
