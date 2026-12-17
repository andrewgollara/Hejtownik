@file:OptIn(ExperimentalTime::class)

package pl.hejtownik.core.repo

import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.jsonHeaders
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.ExperimentalTime

class WordMatchRepositoryTest {

    private val flags = ContentFlags(showNsfw = false, showControversial = false, showWarContent = false)

    private fun io.ktor.client.engine.mock.MockRequestHandleScope.world(r: io.ktor.client.request.HttpRequestData): io.ktor.client.request.HttpResponseData {
        val path = r.url.encodedPath
        val p = r.url.parameters
        return when {
            path == "/posts" && p["users[]"] == "ja" ->
                json(envelope(r.page(), 2, (1..4).map { postJson("own${r.page()}$it", "ja", "Kompan", sportText(r.page() * 10 + it), tags = listOf("rower")) }))
            path == "/post-comments" && p["author"] == "ja" ->
                json(envelope(r.page(), 3, (1..5).map { commentJson("oc${r.page()}$it", "ja", "Kompan", sportText(100 + r.page() * 10 + it, 40)) }))
            path == "/users" && p["blocked"] == "1" -> json(envelope(1, 1, listOf(userJson("zablokowany"))))
            path == "/posts" && p["orderBy"] == "p.hotness" && p["period"] == "week" ->
                json(
                    envelope(
                        r.page(), 2,
                        listOf(
                            postJson("h1", "Wysoka", "Specjalista", sportText(1)),
                            postJson("h2", "Kompan1", "Kompan", sportText(2)),
                            postJson("h3", "guru_x", "guru", sportText(3)),
                            postJson("h4", "zablokowany", "GURU", sportText(4)),
                            postJson("h5", "JA", "GURU", sportText(5)),
                            postJson("h6", "Banned", "GURU", sportText(6), status = "banned"),
                            postJson("h7", "Nieznana", "Test rank", sportText(7)),
                            postJson("h8", "zly nick", "GURU", sportText(8)),
                            postJson("h9", "Debiut", "Debiutant", sportText(9)),
                        ),
                    ),
                )
            path == "/post-comments" && p["orderBy"] == "c.numLikes" -> respond("""{"message":"nie"}""", HttpStatusCode.NotFound, jsonHeaders)
            path == "/posts" && p["tags[]"] == "rower" -> json(envelope(1, 1, listOf(postJson("t1", "Taguser", "Mocarz", sportText(11)))))
            path == "/users" && p["orderBy"] == "u.numFollows" && r.page() == 1 -> json(envelope(1, 3, listOf(userJson("Dyrektor", "Lider"), userJson("Nowy", "Statysta"))))
            path == "/users" && p["orderBy"] == "u.numFollows" -> respond("""{"message":"nie"}""", HttpStatusCode.NotFound, jsonHeaders)
            path == "/posts" && p["users[]"] != null ->
                json(envelope(1, 1, (1..3).map { postJson("tl$it", p["users[]"]!!, "GURU", sportText(30 + it), tags = listOf("rower")) }))
            path == "/post-comments" && p["author"] != null -> json(envelope(1, 1, (1..3).map { commentJson("tc$it", p["author"]!!, "GURU", sportText(40 + it, 40)) }))
            else -> respond("""{"message":"?"}""", HttpStatusCode.NotFound, jsonHeaders)
        }
    }

    @Test
    fun ownWordsReadsTwoPostPagesAndThreeCommentPagesAndBuildsAProfile() = runTest {
        val w = wired { world(it) }
        val read = w.repo.ownWords("ja", emptySet(), flags)
        assertTrue(read.complete)
        assertEquals(5, w.requests.size)
        assertEquals(listOf("/posts", "/posts", "/post-comments", "/post-comments", "/post-comments"), w.requests.map { it.url.encodedPath })
        assertEquals(listOf(true, true, true, true, true), w.requests.map { it.method == HttpMethod.Get })
        assertEquals("0", w.requests.first().url.parameters["showNsfw"])
        assertTrue(read.value.profile.stems.isNotEmpty())
        assertEquals(listOf("rower"), read.value.topTags)
        assertFalse(read.value.coldStart)
    }

    @Test
    fun withTooLittleOfTheirOwnTheFollowedTagsAndLikedPostsStandIn() = runTest {
        val w = wired {
            when {
                it.url.encodedPath == "/tags" -> json(envelope(1, 1, listOf("""{"name":"kolarstwo"}""", """{"name":"polityka"}""")))
                it.url.parameters["likedBy"] == "ja" -> json(envelope(1, 1, listOf(postJson("l1", "ktos", text = sportText(8)))))
                it.url.encodedPath == "/posts" -> json(envelope(1, 1, listOf(postJson("o1", "ja", "Kompan", "krotko"))))
                else -> json(envelope(1, 1, emptyList()))
            }
        }
        val read = w.repo.ownWords("ja", emptySet(), flags)
        assertTrue(read.value.coldStart)
        assertEquals(4, w.requests.size)
        assertTrue(w.requests.any { it.url.encodedPath == "/tags" && it.url.parameters["followed"] == "1" })
        assertTrue("kolars" in read.value.profile.stems)
        assertFalse(read.value.profile.stems.keys.any { it.startsWith("polity") })
    }

    @Test
    fun theHarvestKeepsOnlyAuthorsAboveKompanAndDropsTheBlockedSelfInactiveAndUnknown() = runTest {
        val w = wired { world(it) }
        val own = w.repo.ownWords("ja", emptySet(), flags).value
        val read = w.repo.harvest("ja", own, setOf("Lokalny"), flags)
        assertTrue(read.complete, read.toString())
        val names = read.value.candidates.map { it.username }
        assertEquals(listOf("Wysoka", "guru_x", "Taguser", "Dyrektor"), names)
        assertEquals(listOf("Specjalista", "guru", "Mocarz", "Lider"), read.value.candidates.map { it.rank })
        assertTrue(read.value.ranksRecognised)
    }

    @Test
    fun noCounterOfADroppedAuthorSurvives() = runTest {
        val w = wired { world(it) }
        val read = w.repo.harvest("ja", null, emptySet(), flags).value
        val kept = read.candidates.map { it.username.lowercase() }.toSet()
        for (gone in listOf("zablokowany", "ja", "banned", "kompan1", "debiut", "nowy", "nieznana")) assertFalse(gone in kept, gone)

        assertTrue("zablokowany" in read.names && "kompan1" in read.names)
        assertEquals(setOf("wysoka", "kompan1", "guru_x", "zablokowany", "ja", "banned", "nieznana", "debiut", "dyrektor", "nowy"), read.names)
    }

    @Test
    fun aRenamedLadderEndsInRanksNotRecognisedNotAnEmptyDeck() = runTest {
        val w = wired {
            if (it.url.encodedPath == "/posts" && it.url.parameters["orderBy"] == "p.hotness") {
                json(envelope(1, 1, (1..25).map { n -> postJson("s$n", "autor$n", "Nowa ranga $n", sportText(n)) }))
            } else {
                json(envelope(1, 1, emptyList()))
            }
        }
        val read = w.repo.harvest("ja", null, emptySet(), flags)
        assertFalse(read.value.ranksRecognised)
        assertEquals(25, read.value.authorsSeen)
    }

    @Test
    fun anOptionalSourceThatAnswersJsonNotFoundIsSkippedAndTheRunGoesOn() = runTest {
        val w = wired { world(it) }
        val read = w.repo.harvest("ja", null, emptySet(), flags)
        assertTrue(read.complete)
        assertTrue(w.requests.any { it.url.parameters["orderBy"] == "c.numLikes" })
        assertTrue(w.requests.count { it.url.parameters["orderBy"] == "c.numLikes" } == 1)
        assertTrue(w.requests.any { it.url.parameters["orderBy"] == "u.numFollows" && it.page() == 2 })
        assertFalse(w.requests.any { it.url.parameters["orderBy"] == "u.numFollows" && it.page() == 3 })
    }

    @Test
    fun refineReadsTwoCallsPerPersonAndKeepsTheLatestPosts() = runTest {
        val w = wired { world(it) }
        val read = w.repo.refine("Wysoka", "ja", setOf("wysoka"), flags)
        val refined = assertNotNull(read.value)
        assertEquals(2, w.requests.size)
        assertEquals(15, w.requests[0].url.parameters["limit"]?.toInt())
        assertEquals("Wysoka", w.requests[0].url.parameters["users[]"])
        assertEquals(40, w.requests[1].url.parameters["limit"]?.toInt())
        assertEquals(3, refined.latest.size)
        assertTrue(refined.profile.stems.isNotEmpty())
    }

    @Test
    fun aJsonNotFoundOrForbiddenOnOnePersonsTimelineDropsOnlyThatPerson() = runTest {
        for (status in listOf(HttpStatusCode.NotFound, HttpStatusCode.Forbidden)) {
            val w = wired {
                if (it.url.parameters["users[]"] == "Zniknal") respond("""{"message":"nie"}""", status, jsonHeaders) else world(it)
            }
            val gone = w.repo.refine("Zniknal", "ja", emptySet(), flags)
            assertNull(gone.value)
            assertTrue(gone.complete, "the run is not stopped by $status")
            assertEquals(1, w.requests.size)
            assertNotNull(w.repo.refine("Wysoka", "ja", emptySet(), flags).value)
        }
    }

    @Test
    fun everyRequestIsAGetOnAnAllowedPathWithAllowedKeysAndNoNameInAPath() = runTest {
        val w = wired { world(it) }
        val own = w.repo.ownWords("ja", emptySet(), flags).value
        val harvest = w.repo.harvest("ja", own, emptySet(), flags).value
        harvest.candidates.take(2).forEach { w.repo.refine(it.username, "ja", harvest.names, flags) }
        w.repo.latestPosts("Wysoka", flags)
        assertTrue(w.requests.size > 15)
        for (r in w.requests) {
            assertEquals(HttpMethod.Get, r.method)
            assertTrue(r.url.encodedPath in WordRequestGate.PATHS, r.url.encodedPath)
            assertTrue(r.url.parameters.names().all { it in WordRequestGate.KEYS }, r.describe())
            assertTrue(harvest.candidates.none { c -> r.url.encodedPath.contains(c.username, ignoreCase = true) })
        }
    }

    @Test
    fun aNameThatIsNotPlainNeverGoesOut() = runTest {
        val w = wired { world(it) }
        assertNull(w.repo.refine("a/b", "ja", emptySet(), flags).value)
        assertNull(w.repo.refine("zły nick", "ja", emptySet(), flags).value)
        assertEquals(0, w.requests.size)
        assertEquals(emptyList(), w.repo.latestPosts("../x", flags).value)
        assertEquals(0, w.requests.size)
    }

    @Test
    fun theBlockListIsReadFromTheServerNotJustTheLocalMirror() = runTest {
        val w = wired { world(it) }
        val read = w.repo.harvest("ja", null, emptySet(), flags).value
        assertTrue(read.candidates.none { it.username == "zablokowany" })
        val blockedCall = w.requests.first()
        assertEquals("1", blockedCall.url.parameters["blocked"])
    }

    @Test
    fun theFlagsOfTheViewerGoWithEveryPostRead() = runTest {
        val w = wired { world(it) }
        w.repo.latestPosts("Wysoka", ContentFlags(showNsfw = true, showControversial = false, showWarContent = null))
        val q = w.requests.single().url.parameters
        assertEquals("1", q["showNsfw"])
        assertEquals("0", q["showControversial"])
        assertNull(q["showWarContent"])
    }
}
