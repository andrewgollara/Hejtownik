package pl.hejtownik.core.repo

import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.OffsetPage
import pl.hejtownik.core.api.apiOver
import pl.hejtownik.core.api.jsonHeaders
import pl.hejtownik.core.model.Conversation
import pl.hejtownik.core.model.ConversationMessage
import pl.hejtownik.core.model.ConversationStatus
import pl.hejtownik.core.model.SentMessage
import pl.hejtownik.core.testing.FakeTokenSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ConversationRepositoryTest {

    private val uuid = "c0000000-0000-4000-8000-000000000001"

    @Test
    fun listAsksForTheActiveConversationsNewestFirstAndReadsTheFixture() = runTest {
        val h = apiOver(loggedIn()) { fixture("conversation_list.json") }

        val result = HejtoConversationRepository(h.api).list()

        val page = assertIs<ApiResult.Ok<OffsetPage<Conversation>>>(result).value
        assertEquals(2, page.items.size)
        assertEquals(2, page.total)
        assertEquals(ConversationStatus.Active, page.items[0].status)
        val request = h.requests.single()
        assertEquals(HttpMethod.Get, request.method)
        assertEquals("/conversations", request.url.encodedPath)
        assertEquals("0", request.url.parameters["offset"])
        assertEquals("20", request.url.parameters["limit"])
        assertEquals("active", request.url.parameters["status"])
        assertEquals("lm.createdAt", request.url.parameters["orderBy"])
        assertEquals("desc", request.url.parameters["orderDir"])
        assertEquals(null, request.url.parameters["query"])
        assertEquals(BEARER, request.headers[HttpHeaders.Authorization])
    }

    @Test
    fun listCanAskForArchivedAnOffsetAndAQuery() = runTest {
        val h = apiOver(loggedIn()) { fixture("conversation_list.json") }

        HejtoConversationRepository(h.api).list(status = ConversationListStatus.Archived, query = "  anna  ", offset = 40, pageSize = 10)

        val parameters = h.requests.single().url.parameters
        assertEquals("archived", parameters["status"])
        assertEquals("anna", parameters["query"])
        assertEquals("40", parameters["offset"])
        assertEquals("10", parameters["limit"])
    }

    @Test
    fun aBlankQueryAndANegativeOffsetAreNotSent() = runTest {
        val h = apiOver(loggedIn()) { fixture("conversation_list.json") }

        HejtoConversationRepository(h.api).list(query = "   ", offset = -5)

        val parameters = h.requests.single().url.parameters
        assertEquals(null, parameters["query"])
        assertEquals("0", parameters["offset"])
    }

    @Test
    fun theListPageSizeIsSnappedToTheValuesTheApiAccepts() = runTest {
        val expected = mapOf(0 to "5", 7 to "10", 15 to "20", 30 to "50", 500 to "50")
        for ((requested, sent) in expected) {
            val h = apiOver(loggedIn()) { fixture("conversation_list.json") }
            HejtoConversationRepository(h.api).list(pageSize = requested)
            assertEquals(sent, h.requests.single().url.parameters["limit"], "pageSize=$requested")
        }
    }

    @Test
    fun theLivePageNumberEnvelopeIsAcceptedToo() = runTest {
        val h = apiOver(loggedIn()) { fixture("conversation_list_page_envelope.json") }

        val page = assertIs<ApiResult.Ok<OffsetPage<Conversation>>>(HejtoConversationRepository(h.api).list()).value

        assertEquals(10, page.offset)
        assertEquals(25, page.total)
        assertEquals(11, page.nextOffset)
    }

    @Test
    fun detailsAlwaysSaysWhetherToMarkAsRead() = runTest {
        for ((mark, wire) in listOf(true to "1", false to "0")) {
            val h = apiOver(loggedIn()) { fixture("conversation_details.json") }

            val result = HejtoConversationRepository(h.api).details(uuid, markAsRead = mark)

            assertEquals(uuid, assertIs<ApiResult.Ok<Conversation>>(result).value.uuid)
            val request = h.requests.single()
            assertEquals("/conversations/$uuid", request.url.encodedPath)
            assertEquals(wire, request.url.parameters["markAsRead"], "markAsRead=$mark")
        }
    }

    @Test
    fun messagesAreRequestedNewestFirstWithOffsetPaging() = runTest {
        val h = apiOver(loggedIn()) { fixture("conversation_messages.json") }

        val result = HejtoConversationRepository(h.api).messages(uuid, offset = 20, pageSize = 50)

        val page = assertIs<ApiResult.Ok<OffsetPage<ConversationMessage>>>(result).value
        assertEquals(3, page.items.size)
        val request = h.requests.single()
        assertEquals("/conversations/$uuid/messages", request.url.encodedPath)
        assertEquals("20", request.url.parameters["offset"])
        assertEquals("50", request.url.parameters["limit"])
        assertEquals("m.createdAt", request.url.parameters["orderBy"])
        assertEquals("desc", request.url.parameters["orderDir"])
        assertEquals(null, request.url.parameters["markAsRead"], "reading messages is not asked to mark anything read")
    }

    @Test
    fun markReadReadsTheDetailsWithMarkAsReadAndDiscardsTheBody() = runTest {
        val h = apiOver(loggedIn()) { respond("this is not json at all", HttpStatusCode.OK, jsonHeaders) }

        val result = HejtoConversationRepository(h.api).markRead(uuid)

        assertEquals(ApiResult.Ok(Unit), result)
        val request = h.requests.single()
        assertEquals(HttpMethod.Get, request.method)
        assertEquals("/conversations/$uuid", request.url.encodedPath)
        assertEquals("1", request.url.parameters["markAsRead"])
    }

    @Test
    fun aBodyOverOneMiBIsADecodingErrorNotAnOutOfMemory() = runTest {
        val huge = """{"offset":0,"limit":20,"total":1,"_embedded":{"items":[{"uuid":"m1","content":"${"x".repeat(1_048_700)}"}]}}"""
        val h = apiOver(loggedIn()) { respond(huge, HttpStatusCode.OK, jsonHeaders) }

        val error = assertIs<ApiResult.Err>(HejtoConversationRepository(h.api).messages(uuid)).error

        assertIs<ApiError.Decoding>(error)
    }

    @Test
    fun startPostsTheUsernameAndReadsTheUuidFromTheBody() = runTest {
        val h = apiOver(loggedIn()) { respond("""{"uuid":"new-1"}""", HttpStatusCode.Created, jsonHeaders) }

        val result = HejtoConversationRepository(h.api).start("@bartek_test ")

        assertEquals(ApiResult.Ok("new-1"), result)
        val request = h.requests.single()
        assertEquals(HttpMethod.Post, request.method)
        assertEquals("/conversations", request.url.encodedPath)
        assertEquals("""{"participants":[{"username":"bartek_test"}]}""", request.bodyText())
    }

    @Test
    fun startFallsBackToTheLocationHeader() = runTest {
        for (location in listOf("/conversations/new-2", "https://api.hejto.pl/conversations/new-2", "/conversations/new-2/", "/conversations/new-2?x=1")) {
            val h = apiOver(loggedIn()) { respond("", HttpStatusCode.Created, headersOf(HttpHeaders.Location, location)) }

            assertEquals(ApiResult.Ok("new-2"), HejtoConversationRepository(h.api).start("bartek_test"), location)
        }
    }

    @Test
    fun theBodyUuidWinsOverTheLocation() = runTest {
        val h = apiOver(loggedIn()) {
            respond("""{"uuid":"from-body"}""", HttpStatusCode.Created, headers = headersOf(HttpHeaders.Location, "/conversations/from-header"))
        }

        assertEquals(ApiResult.Ok("from-body"), HejtoConversationRepository(h.api).start("bartek_test"))
    }

    @Test
    fun startWithNeitherAUuidNorALocationIsAValidationError() = runTest {
        val h = apiOver(loggedIn()) { respond("", HttpStatusCode.Created) }

        val error = assertIs<ApiResult.Err>(HejtoConversationRepository(h.api).start("bartek_test")).error

        assertIs<ApiError.Validation>(error)
    }

    @Test
    fun aLocationThatIsNotAUuidIsNotTrusted() = runTest {
        for (location in listOf("/conversations/..", "/conversations/a b", "/conversations/" + "a".repeat(65), "/conversations/", "", "/conversations/a%2Fb", "/conversations/a;b")) {
            val h = apiOver(loggedIn()) { respond("", HttpStatusCode.Created, headersOf(HttpHeaders.Location, location)) }

            val error = assertIs<ApiResult.Err>(HejtoConversationRepository(h.api).start("bartek_test"), location).error

            assertIs<ApiError.Validation>(error, location)
        }
    }

    @Test
    fun aBodyUuidThatIsNotAUuidFallsBackToTheLocation() = runTest {
        val h = apiOver(loggedIn()) {
            respond("""{"uuid":"../../x"}""", HttpStatusCode.Created, headers = headersOf(HttpHeaders.Location, "/conversations/ok-3"))
        }

        assertEquals(ApiResult.Ok("ok-3"), HejtoConversationRepository(h.api).start("bartek_test"))
    }

    @Test
    fun startRejectsABlankOrOddUsernameBeforeAnyRequest() = runTest {
        for (name in listOf("", "   ", "@", "../x", "a b", "x/y", "a".repeat(65), "...", "żółw")) {
            val h = apiOver(loggedIn()) { respond("""{"uuid":"x"}""", HttpStatusCode.Created, jsonHeaders) }

            val error = assertIs<ApiResult.Err>(HejtoConversationRepository(h.api).start(name), "name=$name").error

            assertIs<ApiError.Validation>(error, "name=$name")
            assertEquals(0, h.requests.size, "name=$name")
        }
    }

    @Test
    fun startMapsAServerRefusalWithItsFieldErrors() = runTest {
        val h = apiOver(loggedIn()) { respond("""{"errors":{"participants":["Nie mozna"]}}""", HttpStatusCode.BadRequest, jsonHeaders) }

        val error = assertIs<ApiResult.Err>(HejtoConversationRepository(h.api).start("bartek_test")).error

        assertEquals(mapOf("participants" to listOf("Nie mozna")), assertIs<ApiError.Validation>(error).fields)
    }

    @Test
    fun sendPostsTheTrimmedTextAndAnEmptyAttachmentList() = runTest {
        val h = apiOver(loggedIn()) { respond("", HttpStatusCode.Created) }

        val result = HejtoConversationRepository(h.api).send(uuid, "  hej, co slychac?\n")

        assertEquals(ApiResult.Ok(SentMessage(null)), result)
        val request = h.requests.single()
        assertEquals(HttpMethod.Post, request.method)
        assertEquals("/conversations/$uuid/messages", request.url.encodedPath)
        assertEquals("""{"content":"hej, co slychac?","attachments":[]}""", request.bodyText())
    }

    @Test
    fun sendPostsTheUploadedPicturesNumberedFromOneInTheOrderGiven() = runTest {
        val h = apiOver(loggedIn()) { respond("", HttpStatusCode.Created) }

        val result = HejtoConversationRepository(h.api).send(uuid, " zobacz ", listOf("img-a", "img-b"))

        assertEquals(ApiResult.Ok(SentMessage(null)), result)
        assertEquals(
            """{"content":"zobacz","attachments":[{"uuid":"img-a","position":1},{"uuid":"img-b","position":2}]}""",
            h.requests.single().bodyText(),
        )
    }

    @Test
    fun sendAllowsAnEmptyTextWhenThereIsAPicture() = runTest {
        val h = apiOver(loggedIn()) { respond("", HttpStatusCode.Created) }

        val result = HejtoConversationRepository(h.api).send(uuid, "  ", listOf("img-a"))

        assertIs<ApiResult.Ok<SentMessage>>(result)
        assertEquals("""{"content":"","attachments":[{"uuid":"img-a","position":1}]}""", h.requests.single().bodyText())
    }

    @Test
    fun sendRefusesMoreThanFourPicturesBeforeAnyRequest() = runTest {
        val h = apiOver(loggedIn()) { respond("", HttpStatusCode.Created) }

        val error = assertIs<ApiResult.Err>(HejtoConversationRepository(h.api).send(uuid, "hej", List(5) { "img-$it" })).error

        assertIs<ApiError.Validation>(error)
        assertEquals(0, h.requests.size)
        assertIs<ApiResult.Ok<SentMessage>>(HejtoConversationRepository(apiOver(loggedIn()) { respond("", HttpStatusCode.Created) }.api).send(uuid, "hej", List(4) { "img-$it" }))
    }

    @Test
    fun sendRefusesAHostilePictureIdBeforeAnyRequest() = runTest {
        val h = apiOver(loggedIn()) { respond("", HttpStatusCode.Created) }

        val error = assertIs<ApiResult.Err>(HejtoConversationRepository(h.api).send(uuid, "hej", listOf("../x"))).error

        assertIs<ApiError.Validation>(error)
        assertEquals(0, h.requests.size)
    }

    @Test
    fun sendReadsTheNewMessageUuidFromTheBodyOrTheLocation() = runTest {
        val fromBody = apiOver(loggedIn()) { respond("""{"uuid":"m-body","content":"hej"}""", HttpStatusCode.Created, jsonHeaders) }
        assertEquals(ApiResult.Ok(SentMessage("m-body")), HejtoConversationRepository(fromBody.api).send(uuid, "hej"))

        val fromLocation = apiOver(loggedIn()) {
            respond("", HttpStatusCode.Created, headersOf(HttpHeaders.Location, "/conversations/$uuid/messages/m-loc"))
        }
        assertEquals(ApiResult.Ok(SentMessage("m-loc")), HejtoConversationRepository(fromLocation.api).send(uuid, "hej"))

        val garbage = apiOver(loggedIn()) { respond("<html>ok</html>", HttpStatusCode.Created) }
        assertEquals(ApiResult.Ok(SentMessage(null)), HejtoConversationRepository(garbage.api).send(uuid, "hej"))
    }

    @Test
    fun sendRefusesABlankTextBeforeAnyRequest() = runTest {
        for (text in listOf("", "   ", "\n\t ")) {
            val h = apiOver(loggedIn()) { respond("", HttpStatusCode.Created) }

            val error = assertIs<ApiResult.Err>(HejtoConversationRepository(h.api).send(uuid, text)).error

            assertIs<ApiError.Validation>(error)
            assertEquals(0, h.requests.size)
        }
    }

    @Test
    fun sendDoesNotRetryAfterANetworkFailure() = runTest {

        var attempts = 0
        val h = apiOver(loggedIn()) {
            attempts++
            throw IllegalStateException("connection reset")
        }

        val error = assertIs<ApiResult.Err>(HejtoConversationRepository(h.api).send(uuid, "hej")).error

        assertIs<ApiError.Network>(error)
        assertEquals(1, attempts)
    }

    @Test
    fun sendDoesNotRetryAServerErrorEither() = runTest {
        val h = apiOver(loggedIn()) { respond("", HttpStatusCode.InternalServerError) }

        assertEquals(ApiResult.Err(ApiError.Server(500)), HejtoConversationRepository(h.api).send(uuid, "hej"))
        assertEquals(1, h.requests.size)
    }

    @Test
    fun sendMapsForbiddenAndRateLimits() = runTest {
        val forbidden = apiOver(loggedIn()) { respond("""{"message":"Uzytkownik zablokowal"}""", HttpStatusCode.Forbidden, jsonHeaders) }
        assertEquals(ApiError.Forbidden, assertIs<ApiResult.Err>(HejtoConversationRepository(forbidden.api).send(uuid, "hej")).error)

        val limited = apiOver(loggedIn()) { respond("", HttpStatusCode.TooManyRequests, headersOf(HttpHeaders.RetryAfter, "120")) }
        val error = assertIs<ApiError.RateLimited>(assertIs<ApiResult.Err>(HejtoConversationRepository(limited.api).send(uuid, "hej")).error)
        assertEquals(120, error.retryAfter?.inWholeSeconds)
    }

    @Test
    fun archiveUnarchiveAndDeleteUseTheDocumentedPaths() = runTest {
        val h = apiOver(loggedIn()) { respond("", HttpStatusCode.OK) }
        val repo = HejtoConversationRepository(h.api)

        assertEquals(ApiResult.Ok(Unit), repo.archive(uuid))
        assertEquals(ApiResult.Ok(Unit), repo.unarchive(uuid))
        assertEquals(ApiResult.Ok(Unit), repo.delete(uuid))
        assertEquals(ApiResult.Ok(Unit), repo.deleteMessage(uuid, "m-1"))

        assertEquals(
            listOf(
                HttpMethod.Put to "/conversations/$uuid/archived",
                HttpMethod.Put to "/conversations/$uuid/active",
                HttpMethod.Delete to "/conversations/$uuid",
                HttpMethod.Delete to "/conversations/$uuid/messages/m-1",
            ),
            h.requests.map { it.method to it.url.encodedPath },
        )
    }

    @Test
    fun writesMapNotFoundAndForbidden() = runTest {
        val gone = apiOver(loggedIn()) { respond("""{"message":"nie ma"}""", HttpStatusCode.NotFound, jsonHeaders) }
        assertEquals(ApiResult.Err(ApiError.NotFound), HejtoConversationRepository(gone.api).delete(uuid))

        val notMine = apiOver(loggedIn()) { respond("", HttpStatusCode.Forbidden) }
        assertEquals(ApiError.Forbidden, assertIs<ApiResult.Err>(HejtoConversationRepository(notMine.api).deleteMessage(uuid, "m-1")).error)
    }

    @Test
    fun everyFunctionNeedsALoginAndSendsNothingWithoutOne() = runTest {
        val h = apiOver(FakeTokenSource(token = null)) { respond("", HttpStatusCode.OK, jsonHeaders) }
        val repo = HejtoConversationRepository(h.api)

        val results = listOf(
            repo.list(),
            repo.details(uuid, markAsRead = false),
            repo.messages(uuid),
            repo.start("bartek_test"),
            repo.send(uuid, "hej"),
            repo.markRead(uuid),
            repo.archive(uuid),
            repo.unarchive(uuid),
            repo.delete(uuid),
            repo.deleteMessage(uuid, "m-1"),
        )

        for (result in results) assertEquals(ApiResult.Err(ApiError.Unauthorized), result)
        assertEquals(0, h.requests.size)
    }

    @Test
    fun oddUuidsAreRejectedBeforeAnyRequest() = runTest {
        for (bad in listOf("", "  ", "..", ".", "a/b", "a b", "a?b", "a#b", "a".repeat(65), "a%2Fb", "żółw")) {
            val h = apiOver(loggedIn()) { respond("", HttpStatusCode.OK, jsonHeaders) }
            val repo = HejtoConversationRepository(h.api)

            val results = listOf(
                repo.details(bad, markAsRead = false),
                repo.messages(bad),
                repo.send(bad, "hej"),
                repo.markRead(bad),
                repo.archive(bad),
                repo.unarchive(bad),
                repo.delete(bad),
                repo.deleteMessage(bad, "m-1"),
                repo.deleteMessage(uuid, bad),
            )

            for (result in results) assertIs<ApiError.Validation>(assertIs<ApiResult.Err>(result, "uuid='$bad'").error, "uuid='$bad'")
            assertEquals(0, h.requests.size, "uuid='$bad'")
        }
    }

    @Test
    fun aGoodUuidIsAcceptedInItsRealForms() = runTest {
        val h = apiOver(loggedIn()) { respond("", HttpStatusCode.OK, jsonHeaders) }

        assertTrue(HejtoConversationRepository(h.api).archive("019e0a3c-7b1d-7c5e-9a21-4f6d2b8e1c07") is ApiResult.Ok)
    }
}
