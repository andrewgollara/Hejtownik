package pl.hejtownik.tor

import kotlin.test.Test
import kotlin.test.assertEquals

class TorStatusPollerTest {
    private class FakeProbe(private val answers: Map<String, String?>) : TorProbe {
        val asked = mutableListOf<String>()
        override fun info(key: String): String? = answers[key].also { asked += key }
    }

    private fun poll(phase: String?, socks: String? = "\"127.0.0.1:9150\"", http: String? = "\"127.0.0.1:9151\""): Pair<TorStatus, FakeProbe> {
        val probe = FakeProbe(mapOf("status/bootstrap-phase" to phase, "net/listeners/socks" to socks, "net/listeners/httptunnel" to http))
        return TorStatusPoller(probe, pid = 55).poll() to probe
    }

    @Test
    fun beforeTheControlSocketAnswersThePercentIsUnknown() {
        assertEquals(TorStatus.Starting(null, 55), poll(null).first)
    }

    @Test
    fun whileBootstrappingItReportsThePercentAndAsksNothingElse() {
        val (status, probe) = poll("NOTICE BOOTSTRAP PROGRESS=45 TAG=loading_descriptors SUMMARY=\"x\"")
        assertEquals(TorStatus.Starting(45, 55), status)
        assertEquals(listOf("status/bootstrap-phase"), probe.asked, "the listeners are only read when tor is done")
    }

    @Test
    fun atOneHundredPercentItIsReadyOnTheRealPorts() {
        assertEquals(TorStatus.Ready(9150, 9151, 55), poll("NOTICE BOOTSTRAP PROGRESS=100 TAG=done SUMMARY=\"Done\"").first)
    }

    @Test
    fun theHttpTunnelPortIsOptional() {
        assertEquals(TorStatus.Ready(9150, null, 55), poll("NOTICE BOOTSTRAP PROGRESS=100 TAG=done", http = "").first)
        assertEquals(TorStatus.Ready(9150, null, 55), poll("NOTICE BOOTSTRAP PROGRESS=100 TAG=done", http = "\"192.168.1.1:8118\"").first)
    }

    @Test
    fun doneWithoutALoopbackSocksListenerIsAFailureNeverReady() {
        for (socks in listOf(null, "", "\"0.0.0.0:9050\"", "\"[::1]:9050\"", "\"unix:/x\"")) {
            assertEquals(TorStatus.Failed(TorFailure.NoListener, 55), poll("NOTICE BOOTSTRAP PROGRESS=100 TAG=done", socks = socks).first, "socks=$socks")
        }
    }

    @Test
    fun anUnreadableBootstrapAnswerIsNeverTakenForDone() {
        assertEquals(TorStatus.Starting(null, 55), poll("garbage").first)
    }
}
