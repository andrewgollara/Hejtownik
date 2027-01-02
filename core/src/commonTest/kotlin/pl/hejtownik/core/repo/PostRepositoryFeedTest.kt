package pl.hejtownik.core.repo

import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.api.apiOver
import pl.hejtownik.core.api.jsonHeaders
import pl.hejtownik.core.model.Post
import pl.hejtownik.core.model.PostType
import pl.hejtownik.core.testing.FakeTokenSource
import pl.hejtownik.core.testing.readFixture
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PostRepositoryFeedTest {

    private suspend fun feedRequest(query: FeedQuery): HttpRequestData {
        val h = harnessReplaying("posts_page1_limit3.json")
        HejtoPostRepository(h.api).feed(query)
        return h.requests.single()
    }



    @Test
    fun everyFeedSortMapsToItsOrderByWithDescendingOrder() = runTest {
        val expected = mapOf(
            FeedSort.Newest to "p.createdAt",


            FeedSort.Hot to "p.hotness",
            FeedSort.MostLiked to "p.numLikes",
            FeedSort.MostCommented to "p.numComments",
            FeedSort.Random to "rand",
        )
        assertEquals(FeedSort.entries.toSet(), expected.keys, "a new FeedSort needs a mapping and a test")
        for ((sort, orderBy) in expected) {
            val request = feedRequest(FeedQuery(sort = sort, period = Period.Week))
            assertEquals("orderBy=$orderBy&orderDir=desc&period=week&page=1&limit=20", request.url.encodedQuery, "$sort")
        }
    }

    @Test
    fun everyPeriodMapsToItsWireValue() = runTest {
        val expected = mapOf(
            Period.Hours3 to "3h",
            Period.Hours6 to "6h",
            Period.Hours12 to "12h",
            Period.Hours24 to "24h",
            Period.Week to "week",
            Period.Month to "month",
            Period.All to "all",
        )
        assertEquals(Period.entries.toSet(), expected.keys, "a new Period needs a mapping and a test")
        for ((period, wire) in expected) {
            val request = feedRequest(FeedQuery(sort = FeedSort.Hot, period = period))
            assertEquals("orderBy=p.hotness&orderDir=desc&period=$wire&page=1&limit=20", request.url.encodedQuery, "$period")
        }
    }

    @Test
    fun theDefaultQueryIsTheNewestPostsOfAllTime() = runTest {
        val request = feedRequest(FeedQuery())
        assertEquals("orderBy=p.createdAt&orderDir=desc&period=all&page=1&limit=20", request.url.encodedQuery)
        assertEquals(HttpMethod.Get, request.method)
        assertEquals("/posts", request.url.encodedPath)
    }



    @Test
    fun pageAndPageSizeBecomePageAndLimit() = runTest {
        val request = feedRequest(FeedQuery(page = 3, pageSize = 50))
        assertEquals("3", request.url.parameters["page"])
        assertEquals("50", request.url.parameters["limit"])
    }

    @Test
    fun aNonPositivePageOrSizeIsRaisedToOneInsteadOfBeingSent() = runTest {
        val request = feedRequest(FeedQuery(page = 0, pageSize = -5))
        assertEquals("1", request.url.parameters["page"])
        assertEquals("1", request.url.parameters["limit"])
    }

    @Test
    fun aPageSizeOutsideOneToFiftyIsClamped() = runTest {
        val expected = mapOf(-5 to "1", 0 to "1", 1 to "1", 20 to "20", 50 to "50", 51 to "50", 1000 to "50")
        for ((requested, sent) in expected) {
            val request = feedRequest(FeedQuery(pageSize = requested))
            assertEquals(sent, request.url.parameters["limit"], "pageSize=$requested")
        }
    }



    @Test
    fun repeatedKeysGoOutWithTheirBracketsPercentEncoded() = runTest {

        val request = feedRequest(
            FeedQuery(tags = listOf("polityka", "sport"), types = listOf(PostType.Article, PostType.Link), search = "kot"),
        )
        assertEquals(
            "orderBy=p.createdAt&orderDir=desc&period=all&page=1&limit=20" +
                "&tags%5B%5D=polityka&tags%5B%5D=sport&type%5B%5D=article&type%5B%5D=link&query=kot",
            request.url.encodedQuery,
        )
    }


    @Test
    fun aPostSearchIsNotWildcardEscaped() = runTest {


        val request = feedRequest(FeedQuery(search = "hyde_park 100%"))
        assertEquals("hyde_park 100%", request.url.parameters["query"])
    }

    @Test
    fun aSearchIsTheQueryParameterPercentEncodedWithAllTimeAndThePage() = runTest {

        val request = feedRequest(FeedQuery(search = "  żółw  ", period = Period.All, page = 3, types = listOf(PostType.Link)))
        assertEquals("żółw", request.url.parameters["query"])
        assertEquals("all", request.url.parameters["period"])
        assertEquals("3", request.url.parameters["page"])
        assertTrue("query=%C5%BC%C3%B3%C5%82w" in request.url.encodedQuery, request.url.encodedQuery)
        assertEquals(listOf("link"), request.url.parameters.getAll("type[]"))
    }

    @Test
    fun tagsRepeatTheTagsKeyOncePerTag() = runTest {
        val request = feedRequest(FeedQuery(tags = listOf("polityka", "sport")))
        assertEquals(listOf("polityka", "sport"), request.url.parameters.getAll("tags[]"))
    }

    @Test
    fun tagsAreCleanedUpBeforeTheyAreSent() = runTest {
        val request = feedRequest(FeedQuery(tags = listOf("#polityka", " sport ", "", "  ", "polityka", "#")))
        assertEquals(listOf("polityka", "sport"), request.url.parameters.getAll("tags[]"), "a leading #, blanks and duplicates are dropped")
    }

    @Test
    fun polishTagNamesSurviveTheQueryString() = runTest {
        val request = feedRequest(FeedQuery(tags = listOf("żółć")))
        assertEquals(listOf("żółć"), request.url.parameters.getAll("tags[]"))
    }

    @Test
    fun postTypesRepeatTheTypeKeyAndLeaveOutUnknown() = runTest {
        val request = feedRequest(FeedQuery(types = listOf(PostType.Article, PostType.Unknown, PostType.Link, PostType.Article)))
        assertEquals(listOf("article", "link"), request.url.parameters.getAll("type[]"))
    }

    @Test
    fun communityAndSearchBecomeCommunityAndQuery() = runTest {
        val request = feedRequest(FeedQuery(community = "hydepark", search = "kot i pies"))
        assertEquals("hydepark", request.url.parameters["community"])
        assertEquals("kot i pies", request.url.parameters["query"])
    }

    @Test
    fun blankFiltersAreNotSent() = runTest {
        val request = feedRequest(FeedQuery(community = "  ", search = ""))
        assertNull(request.url.parameters["community"])
        assertNull(request.url.parameters["query"])
        assertNull(request.url.parameters.getAll("tags[]"))
        assertNull(request.url.parameters.getAll("type[]"))
    }

    @Test
    fun everyFilterAtOnce() = runTest {
        val request = feedRequest(
            FeedQuery(
                sort = FeedSort.MostLiked,
                period = Period.Month,
                tags = listOf("a", "b"),
                community = "polska",
                types = listOf(PostType.Discussion),
                search = "x",
                page = 2,
                pageSize = 10,
            ),
        )
        val p = request.url.parameters
        assertEquals("p.numLikes", p["orderBy"])
        assertEquals("desc", p["orderDir"])
        assertEquals("month", p["period"])
        assertEquals(listOf("a", "b"), p.getAll("tags[]"))
        assertEquals("polska", p["community"])
        assertEquals(listOf("discussion"), p.getAll("type[]"))
        assertEquals("x", p["query"])
        assertEquals("2", p["page"])
        assertEquals("10", p["limit"])
    }



    @Test
    fun usersRepeatTheUsersKeyWithItsBracketsPercentEncoded() = runTest {

        val request = feedRequest(FeedQuery(users = listOf("kasia", "jan.kowalski_2")))
        assertEquals(
            "orderBy=p.createdAt&orderDir=desc&period=all&page=1&limit=20&users%5B%5D=kasia&users%5B%5D=jan.kowalski_2",
            request.url.encodedQuery,
        )
        assertEquals(listOf("kasia", "jan.kowalski_2"), request.url.parameters.getAll("users[]"))
    }

    @Test
    fun usersAreCleanedUpBeforeTheyAreSent() = runTest {
        val request = feedRequest(FeedQuery(users = listOf("@kasia", " jan ", "", "  ", "kasia", "@")))
        assertEquals(listOf("kasia", "jan"), request.url.parameters.getAll("users[]"), "a leading @, blanks and duplicates are dropped")
    }

    @Test
    fun aUsernameCannotSmuggleAnotherParameterIntoTheQuery() = runTest {
        val request = feedRequest(FeedQuery(users = listOf("a&users[]=b#c d")))
        assertEquals(listOf("a&users[]=b#c d"), request.url.parameters.getAll("users[]"), "it stays one encoded value")
        assertEquals(1, request.url.parameters.getAll("users[]")?.size)
    }

    @Test
    fun followedAndFavoritedAreSentAsOneOnlyWhenSwitchedOn() = runTest {
        val off = feedRequest(FeedQuery())
        assertNull(off.url.parameters["followed"])
        assertNull(off.url.parameters["favorited"])

        val on = feedRequest(FeedQuery(followed = true, favorited = true))
        assertEquals("1", on.url.parameters["followed"])
        assertEquals("1", on.url.parameters["favorited"])
        assertEquals(
            "orderBy=p.createdAt&orderDir=desc&period=all&page=1&limit=20&followed=1&favorited=1",
            on.url.encodedQuery,
        )
    }



    @Test
    fun contentFlagsAreSentOnlyWhenTheCallerDecidedAndAsOneOrZero() = runTest {

        val unset = feedRequest(FeedQuery())
        assertNull(unset.url.parameters["showNsfw"])
        assertNull(unset.url.parameters["showControversial"])
        assertNull(unset.url.parameters["showWarContent"])

        val mixed = feedRequest(FeedQuery(showNsfw = false, showControversial = true, showWarContent = false))
        assertEquals(
            "orderBy=p.createdAt&orderDir=desc&period=all&page=1&limit=20&showNsfw=0&showControversial=1&showWarContent=0",
            mixed.url.encodedQuery,
        )
    }



    @Test
    fun homepageAndVideoAreSentAsOneOnlyWhenSwitchedOn() = runTest {


        val off = feedRequest(FeedQuery())
        assertNull(off.url.parameters["homepage"])
        assertNull(off.url.parameters["video"])

        val home = feedRequest(FeedQuery(homepage = true))
        assertEquals(
            "orderBy=p.createdAt&orderDir=desc&period=all&page=1&limit=20&homepage=1",
            home.url.encodedQuery,
        )
        val video = feedRequest(FeedQuery(video = true))
        assertEquals(
            "orderBy=p.createdAt&orderDir=desc&period=all&page=1&limit=20&video=1",
            video.url.encodedQuery,
        )
    }

    @Test
    fun theHomePageAndVideoKeysComeAfterTheOlderOnesSoTheirStringsDidNotChange() = runTest {
        val request = feedRequest(
            FeedQuery(
                tags = listOf("a"), types = listOf(PostType.Link, PostType.Article), users = listOf("u"),
                followed = true, favorited = true, likedBy = "x", commentedBy = "y", homepage = true, video = true,
            ),
        )
        assertEquals(
            "orderBy=p.createdAt&orderDir=desc&period=all&page=1&limit=20" +
                "&tags%5B%5D=a&type%5B%5D=link&type%5B%5D=article&users%5B%5D=u&followed=1&favorited=1" +
                "&likedBy=x&commentedBy=y&homepage=1&video=1",
            request.url.encodedQuery,
        )
    }

    @Test
    fun theNewsViewIsTheLinkAndArticleTypesOnTheHomePage() = runTest {

        val request = feedRequest(FeedQuery(homepage = true, types = listOf(PostType.Link, PostType.Article)))
        assertEquals(listOf("link", "article"), request.url.parameters.getAll("type[]"))
        assertEquals("1", request.url.parameters["homepage"])
    }

    @Test
    fun theRandomSortSendsOrderByRandAndOrderDirDesc() = runTest {

        val request = feedRequest(FeedQuery(sort = FeedSort.Random))
        assertEquals("rand", request.url.parameters["orderBy"])
        assertEquals("desc", request.url.parameters["orderDir"])
    }

    @Test
    fun likedByAndCommentedByNameOneUserEach() = runTest {
        val request = feedRequest(FeedQuery(likedBy = " @kasia ", commentedBy = "jan"))
        assertEquals("kasia", request.url.parameters["likedBy"])
        assertEquals("jan", request.url.parameters["commentedBy"])

        val blank = feedRequest(FeedQuery(likedBy = "  ", commentedBy = "@"))
        assertNull(blank.url.parameters["likedBy"])
        assertNull(blank.url.parameters["commentedBy"])
    }

    @Test
    fun theNewFiltersLeaveTheExistingWireFormAlone() = runTest {
        val request = feedRequest(
            FeedQuery(tags = listOf("a"), types = listOf(PostType.Link), community = "c", search = "q", users = listOf("u"), followed = true),
        )
        assertEquals(
            "orderBy=p.createdAt&orderDir=desc&period=all&page=1&limit=20" +
                "&tags%5B%5D=a&type%5B%5D=link&community=c&query=q&users%5B%5D=u&followed=1",
            request.url.encodedQuery,
        )
    }



    @Test
    fun theFeedDecodesTheRecordedPageIntoPosts() = runTest {
        val h = harnessReplaying("posts_page1_limit3.json")
        val result = HejtoPostRepository(h.api).feed(FeedQuery())
        val page: Page<Post> = assertIs<ApiResult.Ok<Page<Post>>>(result).value
        assertEquals(3, page.items.size)
        assertTrue(page.items.all { it.slug.isNotBlank() })
    }

    @Test
    fun theRecordedHomePageAndVideoFeedsDecodeIntoPosts() = runTest {
        for (fixture in listOf("posts_homepage_limit3.json", "posts_video_limit3.json")) {
            val h = harnessReplaying(fixture)
            val page = assertIs<ApiResult.Ok<Page<Post>>>(HejtoPostRepository(h.api).feed(FeedQuery(homepage = fixture.contains("homepage"), video = fixture.contains("video")))).value
            assertEquals(3, page.items.size, fixture)
            assertTrue(page.items.all { it.slug.isNotBlank() }, fixture)
            assertEquals(1, page.page, fixture)
            assertTrue(page.hasNext, "$fixture: the capped total keeps hasNext true")
        }
    }

    @Test
    fun theCommentsTheFeedCarriesInsideAPostAreDecodedWithTheirFlags() = runTest {
        val h = harnessReplaying("posts_homepage_limit3.json")
        val page = assertIs<ApiResult.Ok<Page<Post>>>(HejtoPostRepository(h.api).feed(FeedQuery(homepage = true))).value

        val carried = page.items.flatMap { it.comments }
        assertTrue(carried.isNotEmpty(), "the recorded feed carries comments inside its posts")
        assertTrue(carried.all { it.uuid.isNotBlank() && it.author.username.isNotBlank() && it.postSlug != null })
        assertTrue(carried.none { it.isLiked || it.isReported })
    }



    @Test
    fun aGuestReadsTheFeedWithoutABearer() = runTest {
        val request = feedRequest(FeedQuery())
        assertNull(request.headers[HttpHeaders.Authorization])
    }

    @Test
    fun aLoggedInUserReadsTheFeedWithTheirBearerSoLikesAreTheirs() = runTest {
        val h = apiOver(loggedIn()) { fixture("posts_page1_limit3.json") }
        HejtoPostRepository(h.api).feed(FeedQuery())
        assertEquals(BEARER, h.requests.single().headers[HttpHeaders.Authorization])
    }

    @Test
    fun aMissingTokenNeverBlocksAPublicRead() = runTest {
        val h = apiOver(FakeTokenSource(token = null)) { fixture("posts_page1_limit3.json") }
        assertIs<ApiResult.Ok<Page<Post>>>(HejtoPostRepository(h.api).feed(FeedQuery()))
    }



    @Test
    fun serverErrorsComeBackAsValues() = runTest {
        val bad = apiOver { respond(readFixture("error_400_rfc7807.json"), HttpStatusCode.BadRequest, jsonHeaders) }
        assertIs<ApiError.Validation>(assertIs<ApiResult.Err>(HejtoPostRepository(bad.api).feed(FeedQuery())).error)

        val down = apiOver { respond("", HttpStatusCode.BadGateway) }
        assertEquals(ApiError.Server(502), assertIs<ApiResult.Err>(HejtoPostRepository(down.api).feed(FeedQuery())).error)
    }

    @Test
    fun aBodyThatIsNotAFeedIsADecodingErrorNotAnException() = runTest {
        val h = apiOver { respond("""{"unexpected":true}""", HttpStatusCode.OK, jsonHeaders) }
        val error = assertIs<ApiResult.Err>(HejtoPostRepository(h.api).feed(FeedQuery())).error
        assertEquals("/posts", assertIs<ApiError.Decoding>(error).path)
    }



    @Test
    fun postFetchesTheSlugAndDecodesEveryRecordedType() = runTest {
        for ((fixture, type) in listOf("post_discussion.json" to PostType.Discussion, "post_article.json" to PostType.Article, "post_link.json" to PostType.Link)) {
            val h = harnessReplaying(fixture)
            val post = assertIs<ApiResult.Ok<Post>>(HejtoPostRepository(h.api).post("some-slug-1")).value
            assertEquals(type, post.type)
            val request = h.requests.single()
            assertEquals(HttpMethod.Get, request.method)
            assertEquals("/posts/some-slug-1", request.url.encodedPath)
            assertEquals("", request.url.encodedQuery)
        }
    }

    @Test
    fun postSendsTheBearerWhenThereIsOne() = runTest {
        val h = apiOver(loggedIn()) { fixture("post_discussion.json") }
        HejtoPostRepository(h.api).post("s")
        assertEquals(BEARER, h.requests.single().headers[HttpHeaders.Authorization])
    }

    @Test
    fun postPercentEncodesTheSlugAsASingleSegment() = runTest {
        val h = harnessReplaying("post_discussion.json")
        val repo = HejtoPostRepository(h.api)
        repo.post("zażółć gęślą")
        repo.post("a/b")
        assertEquals("/posts/za%C5%BC%C3%B3%C5%82%C4%87%20g%C4%99%C5%9Bl%C4%85", h.requests[0].url.encodedPath)
        assertEquals("/posts/a%2Fb", h.requests[1].url.encodedPath, "a slash cannot start a new path segment")
    }

    @Test
    fun postRefusesADotSegmentSlugWithoutSendingAnything() = runTest {
        val h = harnessReplaying("post_discussion.json")
        val error = assertIs<ApiResult.Err>(HejtoPostRepository(h.api).post("..")).error
        assertEquals(ApiError.Validation("request path rejected"), error)
        assertEquals(0, h.requests.size)
    }

    @Test
    fun postRefusesABlankSlugWithoutSendingAnything() = runTest {

        val h = harnessReplaying("post_discussion.json")
        val repo = HejtoPostRepository(h.api)
        assertEquals(ApiError.Validation("request path rejected"), assertIs<ApiResult.Err>(repo.post("")).error)
        assertEquals(ApiError.Validation("request path rejected"), assertIs<ApiResult.Err>(repo.post("   ")).error)
        assertEquals(0, h.requests.size)
    }

    @Test
    fun postMapsAnUnknownSlugToNotFound() = runTest {
        val h = apiOver { respond(readFixture("error_404_message.json"), HttpStatusCode.NotFound, jsonHeaders) }
        assertEquals(ApiError.NotFound, assertIs<ApiResult.Err>(HejtoPostRepository(h.api).post("nope")).error)
    }
}
