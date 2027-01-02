package pl.hejtownik.android.route.wg

import android.content.Intent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class FakeTunnelBackend(override val available: Boolean = true) : TunnelBackend {
    private val up = MutableStateFlow(false)
    override val isUp: StateFlow<Boolean> get() = up

    val calls = mutableListOf<String>()

    var consent: Intent? = null

    var upFailure: Throwable? = null

    var stats: TunnelStats = TunnelStats(lastHandshakeEpochMillis = null, rxBytes = 0, txBytes = 0)

    var statsFailure: Throwable? = null

    var statsUnreadable = false

    var downFailures = 0

    var onPoke: () -> Unit = {}

    var beforeUp: suspend () -> Unit = {}

    override fun consentIntent(): Intent? = consent

    override suspend fun up(config: WgConfig) {
        calls += "up"
        beforeUp()
        upFailure?.let { throw it }
        up.value = true
    }

    override suspend fun down() {
        calls += "down"
        if (downFailures > 0) {
            downFailures--
            throw IllegalStateException("down failed; PrivateKey = SECRETMARKER")
        }
        up.value = false
    }

    fun dropFromOutside() {
        up.value = false
    }

    override suspend fun poke(config: WgConfig) {
        calls += "poke"
        onPoke()
    }

    override suspend fun stats(config: WgConfig): TunnelStats? = statsFailure?.let { throw it } ?: if (up.value && !statsUnreadable) stats else null
}
