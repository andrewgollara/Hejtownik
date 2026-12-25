package pl.hejtownik.android.route

import android.app.Application
import android.os.Bundle
import android.os.Message
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.hejtownik.tor.TorFailure
import pl.hejtownik.tor.TorHostProtocol
import pl.hejtownik.tor.TorStatus
import pl.hejtownik.tor.TorStatusMessages
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class TorStatusMessagesTest {

    private fun roundTrip(status: TorStatus): TorStatus? = TorStatusMessages.fromMessage(TorStatusMessages.toMessage(status))

    @Test
    fun everyKindOfStatusSurvivesTheMessage() {
        for (status in listOf(
            TorStatus.Starting(null, 11),
            TorStatus.Starting(0, 11),
            TorStatus.Starting(85, 11),
            TorStatus.Ready(37201, 37202, 11),
            TorStatus.Ready(9150, null, 11),
            TorStatus.Failed(TorFailure.ModuleInvalid, 11),
            TorStatus.Failed(TorFailure.RunnerStopped, 11),
        )) {
            assertEquals(status, roundTrip(status), "$status")
        }
    }

    @Test
    fun aMessageOfAnotherKindIsNotAStatus() {
        assertNull(TorStatusMessages.fromMessage(Message.obtain(null, TorHostProtocol.MSG_REGISTER)))
        assertNull(TorStatusMessages.fromMessage(Message.obtain(null, 99)))
    }

    @Test
    fun aStatusWithoutDataOrWithOutOfRangeNumbersIsDroppedNotTrusted() {
        assertNull(TorStatusMessages.fromMessage(Message.obtain(null, TorHostProtocol.MSG_STATUS)), "no data")
        val ready = TorStatusMessages.toMessage(TorStatus.Ready(9150, null, 11))
        ready.data = Bundle(ready.data).apply { putInt("socks", 70_000) }
        assertNull(TorStatusMessages.fromMessage(ready), "a port out of range is no port")
        val odd = TorStatusMessages.toMessage(TorStatus.Starting(5, 11))
        odd.data = Bundle(odd.data).apply { putInt("state", 42) }
        assertNull(TorStatusMessages.fromMessage(odd), "an unknown state")
        val junk = Message.obtain(null, TorHostProtocol.MSG_STATUS).apply { data = Bundle().apply { putString("state", "ready") } }
        assertNull(TorStatusMessages.fromMessage(junk), "wrong types are not a status")
    }
}
