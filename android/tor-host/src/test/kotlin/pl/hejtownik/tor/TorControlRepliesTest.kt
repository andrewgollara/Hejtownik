package pl.hejtownik.tor

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TorControlRepliesTest {
    @Test
    fun bootstrapPercentIsReadFromTheProgressField() {
        assertEquals(0, TorControlReplies.bootstrapPercent("NOTICE BOOTSTRAP PROGRESS=0 TAG=starting SUMMARY=\"Starting\""))
        assertEquals(45, TorControlReplies.bootstrapPercent("NOTICE BOOTSTRAP PROGRESS=45 TAG=loading_descriptors SUMMARY=\"Loading relay descriptors\""))
        assertEquals(100, TorControlReplies.bootstrapPercent("NOTICE BOOTSTRAP PROGRESS=100 TAG=done SUMMARY=\"Done\""))
        assertEquals(10, TorControlReplies.bootstrapPercent("WARN BOOTSTRAP PROGRESS=10 TAG=conn_done SUMMARY=\"Connected to a relay\" WARNING=\"x\" REASON=NOROUTE COUNT=2"))
    }

    @Test
    fun anUnreadableBootstrapReplyIsUnknownNotZeroAndNotDone() {
        assertNull(TorControlReplies.bootstrapPercent(null))
        assertNull(TorControlReplies.bootstrapPercent(""))
        assertNull(TorControlReplies.bootstrapPercent("NOTICE BOOTSTRAP TAG=done"))
        assertNull(TorControlReplies.bootstrapPercent("NOTICE BOOTSTRAP PROGRESS=abc"))
        assertNull(TorControlReplies.bootstrapPercent("NOTICE BOOTSTRAP PROGRESS=-5"))
        assertNull(TorControlReplies.bootstrapPercent("NOTICE BOOTSTRAP PROGRESS=101"))
        assertNull(TorControlReplies.bootstrapPercent("NOTICE BOOTSTRAP PROGRESS=99999999999999999999"))
        assertNull(TorControlReplies.bootstrapPercent("NOTICE SOMETHING_PROGRESS=50"))
    }

    @Test
    fun aSingleLoopbackListenerGivesItsPort() {
        assertEquals(37201, TorControlReplies.loopbackPort("\"127.0.0.1:37201\""))
        assertEquals(37201, TorControlReplies.loopbackPort("127.0.0.1:37201"))
        assertEquals(1, TorControlReplies.loopbackPort("\"127.0.0.1:1\""))
        assertEquals(65535, TorControlReplies.loopbackPort("\"127.0.0.1:65535\""))
    }

    @Test
    fun anIpv4LoopbackEntryWinsAmongSeveral() {
        assertEquals(9150, TorControlReplies.loopbackPort("\"[::1]:9151\" \"127.0.0.1:9150\""))
        assertEquals(9150, TorControlReplies.loopbackPort("\"127.0.0.1:9150\" \"[::1]:9151\""))
    }

    @Test
    fun aListenerThatIsNotLoopbackMakesTheWholeAnswerUnusable() {

        assertNull(TorControlReplies.loopbackPort("\"0.0.0.0:9050\""))
        assertNull(TorControlReplies.loopbackPort("\"192.168.1.5:9050\""))
        assertNull(TorControlReplies.loopbackPort("\"127.0.0.1:9050\" \"192.168.1.5:9050\""))
        assertNull(TorControlReplies.loopbackPort("\"[::]:9050\""))
        assertNull(TorControlReplies.loopbackPort("\"127.0.0.2:9050\""))
        assertNull(TorControlReplies.loopbackPort("\"localhost:9050\""))
    }

    @Test
    fun onlyAnIpv6LoopbackIsNotEnoughForAnIpv4Proxy() {
        assertNull(TorControlReplies.loopbackPort("\"[::1]:9050\""))
    }

    @Test
    fun aDisabledOrUnreadableListenerHasNoPort() {
        assertNull(TorControlReplies.loopbackPort(null))
        assertNull(TorControlReplies.loopbackPort(""))
        assertNull(TorControlReplies.loopbackPort("   "))
        assertNull(TorControlReplies.loopbackPort("\"unix:/data/x/socks\""))
        assertNull(TorControlReplies.loopbackPort("\"127.0.0.1:0\""))
        assertNull(TorControlReplies.loopbackPort("\"127.0.0.1:65536\""))
        assertNull(TorControlReplies.loopbackPort("\"127.0.0.1:-1\""))
        assertNull(TorControlReplies.loopbackPort("\"127.0.0.1:abc\""))
        assertNull(TorControlReplies.loopbackPort("\"127.0.0.1\""))
        assertNull(TorControlReplies.loopbackPort("\"127.0.0.1:\""))
    }
}
