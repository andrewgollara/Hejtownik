package pl.hejtownik.android.route.tor

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class TorProcessEnderTest {
    private val calls = mutableListOf<String>()

    private fun ender(pids: () -> List<Int>) = TorProcessEnder(
        stopService = { calls += "stop" },
        torPids = pids,
        kill = { calls += "kill $it" },
        patience = 5.seconds,
        step = 100.milliseconds,
        afterKill = 1.seconds,
    )

    @Test
    fun withNoProcessItStopsTheServiceAndReturnsAtOnce() = runTest {
        ender { emptyList() }.end()
        assertEquals(listOf("stop"), calls)
        assertEquals(0, currentTime)
    }

    @Test
    fun itWaitsUntilTheProcessIsGoneAndNeverKillsAProcessThatLeaves() = runTest {
        ender { if (currentTime < 300) listOf(4242) else emptyList() }.end()
        assertEquals(listOf("stop"), calls)
        assertEquals(300, currentTime)
    }

    @Test
    fun aProcessThatStaysIsEndedByForceAfterThePatience() = runTest {
        var alive = true
        val pids = { if (alive) listOf(7, 8) else emptyList() }
        val ender = TorProcessEnder(stopService = { calls += "stop" }, torPids = pids, kill = { calls += "kill $it"; alive = false }, patience = 5.seconds, step = 100.milliseconds, afterKill = 1.seconds)
        ender.end()
        assertEquals(listOf("stop", "kill 7", "kill 8"), calls)
        assertEquals(5_000, currentTime)
    }

    @Test
    fun aProcessThatSurvivesTheKillIsGivenUpOnAfterOneMoreSecond() = runTest {
        ender { listOf(9) }.end()
        assertEquals(listOf("stop", "kill 9"), calls)
        assertEquals(6_000, currentTime)
    }
}
