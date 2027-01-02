package pl.hejtownik.core.bridge

import kotlinx.coroutines.Job

class BridgeSubscription internal constructor(private val job: Job) {
    fun cancel() {
        job.cancel()
    }
}
