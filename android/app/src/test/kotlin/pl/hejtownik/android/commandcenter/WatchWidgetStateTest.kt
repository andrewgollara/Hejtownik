package pl.hejtownik.android.commandcenter

import pl.hejtownik.android.watch.WatchNow
import pl.hejtownik.android.watch.entry
import pl.hejtownik.core.livewatch.hits.WatchHits
import pl.hejtownik.core.watch.WatchList
import pl.hejtownik.core.watch.WatchMatcher
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

class WatchWidgetStateTest {
    private val clock = object : Clock {
        override fun now(): Instant = WatchNow
    }

    @Test
    fun aLoadingListWaitsAndAnUnavailableOrEmptyOneHasNoWords() {
        val snapshot = WatchHits(clock, { null }).state.value
        assertEquals(WatchPresence.Loading, WatchWidgetState.of(snapshot, WatchListState.Loading, WatchNow).presence)
        assertEquals(WatchPresence.NoList, WatchWidgetState.of(snapshot, WatchListState.Unavailable, WatchNow).presence)
        assertEquals(WatchPresence.NoList, WatchWidgetState.of(snapshot, WatchListState.Ready(WatchList()), WatchNow).presence)
        assertEquals(WatchPresence.NoList, WatchWidgetState.of(snapshot, WatchListState.Ready(WatchList(entries = listOf(entry("a", "alfa").copy(enabled = false)))), WatchNow).presence)
    }

    @Test
    fun aListWithWordsIsReadyAndItsToStringPrintsNoWord() {
        val list = WatchList(entries = listOf(entry("a", "alfa")))
        val hits = WatchHits(clock, { WatchMatcher.compile(list.entries) })
        val state = WatchWidgetState.of(hits.state.value, WatchListState.Ready(list), WatchNow)
        assertEquals(WatchPresence.Ready, state.presence)
        assertTrue("alfa" !in state.toString())
        assertEquals(WatchWidgetState.Hidden.presence, WatchPresence.Hidden)
    }
}
