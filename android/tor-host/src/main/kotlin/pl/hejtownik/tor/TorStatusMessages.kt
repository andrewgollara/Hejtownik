package pl.hejtownik.tor

import android.os.Bundle
import android.os.Message

object TorStatusMessages {
    private const val F_STATE = "state"
    private const val F_PERCENT = "percent"
    private const val F_SOCKS = "socks"
    private const val F_HTTP = "http"
    private const val F_PID = "pid"
    private const val F_FAILURE = "failure"

    fun toMessage(status: TorStatus): Message {
        val fields = TorStatusWire.encode(status)
        return Message.obtain(null, TorHostProtocol.MSG_STATUS).apply {
            data = Bundle().apply {
                putInt(F_STATE, fields.state)
                putInt(F_PERCENT, fields.percent)
                putInt(F_SOCKS, fields.socksPort)
                putInt(F_HTTP, fields.httpPort)
                putInt(F_PID, fields.pid)
                putInt(F_FAILURE, fields.failure)
            }
        }
    }

    fun fromMessage(message: Message): TorStatus? {
        if (message.what != TorHostProtocol.MSG_STATUS) return null
        val data = message.data ?: return null
        return try {
            TorStatusWire.decode(
                TorStatusWire.Fields(
                    state = data.getInt(F_STATE, -1),
                    percent = data.getInt(F_PERCENT, -1),
                    socksPort = data.getInt(F_SOCKS, 0),
                    httpPort = data.getInt(F_HTTP, 0),
                    pid = data.getInt(F_PID, 0),
                    failure = data.getInt(F_FAILURE, 0),
                ),
            )
        } catch (_: RuntimeException) {
            null
        }
    }
}
