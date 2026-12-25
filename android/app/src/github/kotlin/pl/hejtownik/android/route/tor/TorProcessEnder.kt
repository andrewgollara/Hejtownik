package pl.hejtownik.android.route.tor

import kotlinx.coroutines.delay
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class TorProcessEnder(
    private val stopService: () -> Unit,
    private val torPids: () -> List<Int>,
    private val kill: (Int) -> Unit,
    private val patience: Duration = 5.seconds,
    private val step: Duration = 100.milliseconds,
    private val afterKill: Duration = 1.seconds,
) {
    suspend fun end() {
        stopService()
        if (waitGone(patience)) return
        for (pid in torPids()) kill(pid)
        waitGone(afterKill)
    }

    private suspend fun waitGone(limit: Duration): Boolean {
        var waited = Duration.ZERO
        while (true) {
            if (torPids().isEmpty()) return true
            if (waited >= limit) return false
            delay(step)
            waited += step
        }
    }
}
