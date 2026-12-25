package pl.hejtownik.tor

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TorProcessTest {
    @Test
    fun onlyTheTorProcessIsTheTorProcess() {
        assertTrue(TorProcess.isTorProcess("pl.hejtownik.app:tor"))
        assertFalse(TorProcess.isTorProcess("pl.hejtownik.app"))
        assertFalse(TorProcess.isTorProcess("pl.hejtownik.app:other"))
        assertFalse(TorProcess.isTorProcess("pl.hejtownik.app:tor2"))
        assertFalse(TorProcess.isTorProcess(""))
        assertFalse(TorProcess.isTorProcess(null))
    }

    @Test
    fun theComponentNamesAreTheClassesThemselves() {

        val loader = javaClass.classLoader
        assertEquals(TorHostComponents.HOST_CLASS, Class.forName(TorHostComponents.HOST_CLASS, false, loader).name)
        val runner = Class.forName(TorHostComponents.RUNNER_CLASS, false, loader)
        assertEquals("org.torproject.jni.TorService", runner.superclass.name)
    }

    @Test
    fun theHostIsNotATorServiceSoItCanFailGracefully() {

        var type: Class<*>? = Class.forName(TorHostComponents.HOST_CLASS, false, javaClass.classLoader)
        while (type != null) {
            assertFalse(type.name == "org.torproject.jni.TorService", "the host must not extend TorService")
            type = type.superclass
        }
    }
}
