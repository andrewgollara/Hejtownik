package pl.hejtownik.tor

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TorStatusTest {
    private fun roundTrip(status: TorStatus) = TorStatusWire.decode(TorStatusWire.encode(status))

    @Test
    fun everyStatusSurvivesTheRoundTrip() {
        for (status in listOf(
            TorStatus.Starting(null, 4242),
            TorStatus.Starting(0, 4242),
            TorStatus.Starting(87, 4242),
            TorStatus.Ready(37201, 37202, 4242),
            TorStatus.Ready(37201, null, 4242),
        ) + TorFailure.entries.map { TorStatus.Failed(it, 4242) }) {
            assertEquals(status, roundTrip(status), "$status")
        }
    }

    private fun fields(state: Int = 1, percent: Int = -1, socks: Int = 9000, http: Int = 0, pid: Int = 77, failure: Int = 0) =
        TorStatusWire.Fields(state = state, percent = percent, socksPort = socks, httpPort = http, pid = pid, failure = failure)

    @Test
    fun aReadyAnswerNeedsAUsableSocksPort() {
        assertEquals(TorStatus.Ready(9000, null, 77), TorStatusWire.decode(fields()))
        assertNull(TorStatusWire.decode(fields(socks = 0)))
        assertNull(TorStatusWire.decode(fields(socks = -1)))
        assertNull(TorStatusWire.decode(fields(socks = 65536)))
    }

    @Test
    fun anOutOfRangeHttpPortIsDroppedNotTrusted() {
        assertEquals(TorStatus.Ready(9000, 8000, 77), TorStatusWire.decode(fields(http = 8000)))
        assertEquals(TorStatus.Ready(9000, null, 77), TorStatusWire.decode(fields(http = 70000)))
        assertEquals(TorStatus.Ready(9000, null, 77), TorStatusWire.decode(fields(http = -3)))
    }

    @Test
    fun aStartingAnswerKeepsOnlyAPercentInRange() {
        assertEquals(TorStatus.Starting(50, 77), TorStatusWire.decode(fields(state = 0, percent = 50)))
        assertEquals(TorStatus.Starting(null, 77), TorStatusWire.decode(fields(state = 0, percent = -1)))
        assertEquals(TorStatus.Starting(null, 77), TorStatusWire.decode(fields(state = 0, percent = 101)))
        assertEquals(TorStatus.Starting(100, 77), TorStatusWire.decode(fields(state = 0, percent = 100)))
    }

    @Test
    fun anUnknownStateOrFailureNeverBecomesReady() {
        assertNull(TorStatusWire.decode(fields(state = 3)))
        assertNull(TorStatusWire.decode(fields(state = -1)))
        assertNull(TorStatusWire.decode(fields(state = 99, socks = 9000)))
        assertEquals(TorStatus.Failed(TorFailure.Unknown, 77), TorStatusWire.decode(fields(state = 2, failure = 12345)))
    }

    @Test
    fun aMessageWithoutAProcessIdIsNotOurs() {
        assertNull(TorStatusWire.decode(fields(pid = 0)))
        assertNull(TorStatusWire.decode(fields(pid = -2)))
    }

    @Test
    fun messageCodesAreDistinct() {
        val codes = listOf(TorHostProtocol.MSG_REGISTER, TorHostProtocol.MSG_UNREGISTER, TorHostProtocol.MSG_STATUS)
        assertEquals(codes.size, codes.toSet().size)
    }
}
