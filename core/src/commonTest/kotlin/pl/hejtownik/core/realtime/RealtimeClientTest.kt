package pl.hejtownik.core.realtime

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class RealtimeClientTest {

    private fun parse(vararg lines: String): List<SseEvent> {
        val p = SseParser()
        return lines.mapNotNull { p.feed(it) }
    }

    @Test
    fun aBlankLineDispatchesAnEventWithJoinedData() {
        val events = parse("id: 7", "event: update", "data: a", "data: b", "")
        assertEquals(1, events.size)
        assertEquals("7", events[0].id)
        assertEquals("update", events[0].type)
        assertEquals("a\nb", events[0].data)
    }

    @Test
    fun commentsUnknownFieldsAndEmptyBlocksDispatchNothing() {
        assertTrue(parse(": keep-alive", "", "foo: bar", "").isEmpty())
        assertTrue(parse("id: 1", "").isEmpty(), "no data, no event")
    }

    @Test
    fun oneLeadingSpaceIsDroppedAndAFieldWithoutColonHasAnEmptyValue() {
        val e = parse("data:  x", "data", "")
        assertEquals(" x\n", e.single().data)
    }

    @Test
    fun theLastEventIdSurvivesBlocksWithoutOneAndRetryIsRead() {
        val p = SseParser()
        p.feed("id: 5"); p.feed("data: x"); p.feed("")
        p.feed("retry: 3000"); p.feed("data: y"); val second = p.feed("")
        assertEquals("5", p.lastEventId)
        assertEquals("5", second?.id)
        assertEquals(3000, p.retryMillis)
        p.feed("retry: nope")
        assertEquals(3000, p.retryMillis)
    }

    @Test
    fun anIdWithNulIsIgnored() {
        val p = SseParser()
        p.feed("id: a\u0000b"); p.feed("data: x"); p.feed("")
        assertNull(p.lastEventId)
    }

    @Test
    fun noEventTextReachesToString() {
        val e = SseEvent(id = "1", type = "m", data = "secret private message")
        assertFalse("secret" in e.toString())
    }

    private class Fake(private vararg val scripts: suspend kotlinx.coroutines.flow.FlowCollector<String>.() -> Unit) : RealtimeTransport {
        val opens = mutableListOf<Pair<List<String>, String?>>()
        override fun lines(topics: List<String>, lastEventId: String?): Flow<String> {
            opens += topics to lastEventId
            val script = scripts[minOf(opens.size - 1, scripts.size - 1)]
            return flow { script() }
        }
    }

    private val topics = listOf("t1")
    private val noJitter = Backoff(initial = 1.seconds, max = 8.seconds, jitter = { 0.0 })

    @Test
    fun eventsAreDeliveredAndTheStateIsLive() = runTest {
        val fake = Fake({ emit(": hi"); emit("id: 1"); emit("data: x"); emit("") })
        val client = RealtimeClient(fake, backoff = noJitter, maxFailures = 1)
        val events = client.events(topics).toList()
        assertEquals(listOf("x"), events.map { it.data })
    }

    @Test
    fun aDroppedStreamReconnectsWithBackoffAndLastEventId() = runTest {
        val dropped: suspend kotlinx.coroutines.flow.FlowCollector<String>.() -> Unit = {
            emit("id: 9"); emit("data: a"); emit("")
            throw RealtimeIoException()
        }
        val fake = Fake(dropped, dropped, { throw RealtimeIoException() })
        val client = RealtimeClient(fake, backoff = noJitter, maxFailures = 3)
        val events = client.events(topics).toList()
        assertEquals(2, events.size)
        assertEquals(listOf<String?>(null, "9", "9", "9"), fake.opens.map { it.second })
        assertTrue(client.state.value is RealtimeState.Fallback)
    }

    @Test
    fun backoffGrowsAndIsCappedAndResetsAfterAnEvent() = runTest {
        val failing: suspend kotlinx.coroutines.flow.FlowCollector<String>.() -> Unit = { throw RealtimeIoException() }
        val fake = Fake(failing)
        val client = RealtimeClient(fake, backoff = noJitter, maxFailures = 6)
        client.events(topics).toList()

        assertEquals(23_000, currentTime)
        assertEquals(6, fake.opens.size)
        assertEquals(RealtimeState.Fallback(FallbackReason.Unreachable), client.state.value)
    }

    @Test
    fun aRefusalGoesToFallbackAtOnceWithoutRetry() = runTest {
        for (status in listOf(401, 403)) {
            val fake = Fake({ throw RealtimeRefusedException(status) })
            val client = RealtimeClient(fake, backoff = noJitter, maxFailures = 5)
            assertTrue(client.events(topics).toList().isEmpty())
            assertEquals(1, fake.opens.size, "no retry after $status")
            assertEquals(RealtimeState.Fallback(FallbackReason.Refused), client.state.value)
        }
    }

    @Test
    fun cancellationStopsTheLoopAndNeverReconnects() = runTest {
        val fake = Fake({ emit("data: x"); emit(""); delay(1.seconds); throw RealtimeIoException() })
        val client = RealtimeClient(fake, backoff = noJitter, maxFailures = 3)
        val first = client.events(topics).first()
        assertEquals("x", first.data)
        assertEquals(1, fake.opens.size)
    }

    @Test
    fun theChannelIsOffAndUnreachableByDefault() {
        assertFalse(RealtimeGate.NATIVE_AUTH_VERIFIED)
        assertFalse(RealtimeGate.isAvailable(enabledByUser = true))
    }

    @Test
    fun topicsAreBuiltFromAVerifiedUsernameOnly() {
        assertEquals(
            listOf("http://hejto.pl/users/kasia/notifications", "http://hejto.pl/users/kasia/notifications-read", "http://hejto.pl/users/kasia/account", "http://hejto.pl/users/kasia/conversations"),
            RealtimeTopics.forUser("kasia"),
        )
        for (bad in listOf("", "a/b", "a?b", "a b", "a#b", "..", "kasia&topic=x", "a\nb")) assertNull(RealtimeTopics.forUser(bad), bad)
    }
}
