package pl.hejtownik.tor

fun interface TorProbe {
    fun info(key: String): String?
}

class TorStatusPoller(private val probe: TorProbe, private val pid: Int) {
    fun poll(): TorStatus {
        val percent = TorControlReplies.bootstrapPercent(probe.info("status/bootstrap-phase")) ?: return TorStatus.Starting(null, pid)
        if (percent < 100) return TorStatus.Starting(percent, pid)
        val socks = TorControlReplies.loopbackPort(probe.info("net/listeners/socks")) ?: return TorStatus.Failed(TorFailure.NoListener, pid)
        val http = TorControlReplies.loopbackPort(probe.info("net/listeners/httptunnel"))
        return TorStatus.Ready(socks, http, pid)
    }
}
