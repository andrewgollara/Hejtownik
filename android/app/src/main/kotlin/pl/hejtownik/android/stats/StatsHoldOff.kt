package pl.hejtownik.android.stats

import kotlinx.coroutines.CancellationException
import pl.hejtownik.core.repo.LimitsStore

fun tinderHoldOff(limits: LimitsStore, now: () -> Long): suspend () -> Long? = {
    try {
        val budget = limits.load()
        val until = maxOf(budget.cooldownUntilMillis, budget.backoffUntilMillis)
        if (until > now()) until else null
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {

        null
    }
}
