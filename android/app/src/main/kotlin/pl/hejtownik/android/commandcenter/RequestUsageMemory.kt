package pl.hejtownik.android.commandcenter

import pl.hejtownik.core.livewatch.DayUsage

class RequestUsageMemory {
    private val lock = Any()
    private var owner: String? = null
    private var usage: DayUsage? = null

    fun restoreFor(account: String?): DayUsage? = synchronized(lock) { usage.takeIf { owner == keyOf(account) } }

    fun keep(account: String?, latest: DayUsage) = synchronized(lock) {
        owner = keyOf(account)
        usage = latest
    }

    fun reset() = synchronized(lock) {
        owner = null
        usage = null
    }

    private fun keyOf(account: String?): String = account?.trim()?.lowercase().orEmpty()
}
