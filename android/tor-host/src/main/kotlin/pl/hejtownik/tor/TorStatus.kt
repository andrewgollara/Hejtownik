package pl.hejtownik.tor

enum class TorFailure(val code: Int) {
    Unknown(0),

    ModuleMissing(1),

    ModuleInvalid(2),

    LinkFailed(3),

    NoListener(4),

    RunnerStopped(5),
    ;

    companion object {
        fun of(code: Int): TorFailure = entries.firstOrNull { it.code == code } ?: Unknown
    }
}

sealed interface TorStatus {
    val pid: Int

    data class Starting(val percent: Int?, override val pid: Int) : TorStatus

    data class Ready(val socksPort: Int, val httpTunnelPort: Int?, override val pid: Int) : TorStatus

    data class Failed(val why: TorFailure, override val pid: Int) : TorStatus
}

object TorHostProtocol {
    const val MSG_REGISTER = 1

    const val MSG_UNREGISTER = 2

    const val MSG_STATUS = 3
}

object TorStatusWire {
    const val STATE_STARTING = 0
    const val STATE_READY = 1
    const val STATE_FAILED = 2

    data class Fields(val state: Int, val percent: Int, val socksPort: Int, val httpPort: Int, val pid: Int, val failure: Int)

    fun encode(status: TorStatus): Fields = when (status) {
        is TorStatus.Starting -> Fields(STATE_STARTING, status.percent ?: -1, 0, 0, status.pid, 0)
        is TorStatus.Ready -> Fields(STATE_READY, -1, status.socksPort, status.httpTunnelPort ?: 0, status.pid, 0)
        is TorStatus.Failed -> Fields(STATE_FAILED, -1, 0, 0, status.pid, status.why.code)
    }

    fun decode(fields: Fields): TorStatus? {
        if (fields.pid <= 0) return null
        return when (fields.state) {
            STATE_STARTING -> TorStatus.Starting(fields.percent.takeIf { it in 0..100 }, fields.pid)
            STATE_READY -> {
                if (fields.socksPort !in 1..65535) return null
                TorStatus.Ready(fields.socksPort, fields.httpPort.takeIf { it in 1..65535 }, fields.pid)
            }
            STATE_FAILED -> TorStatus.Failed(TorFailure.of(fields.failure), fields.pid)
            else -> null
        }
    }
}
