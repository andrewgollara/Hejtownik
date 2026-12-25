package pl.hejtownik.tor

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class TorFilesTest {
    private val noBackup = File("/data/user/0/pl.hejtownik.app/no_backup")

    @Test
    fun theModuleAndTheDataLiveUnderNoBackup() {
        assertEquals(File(noBackup, "tor-module"), TorFiles.moduleRoot(noBackup))
        assertEquals(File(noBackup, "tor"), TorFiles.dataDir(noBackup))
    }

    @Test
    fun theStoreIsTheOneOfTheModuleVersion() {
        val store = TorFiles.moduleStore(noBackup)
        assertEquals(File(noBackup, "tor-module"), store.root)
        assertEquals(TorModulePins.table.moduleVersion, store.moduleVersion)
    }

    @Test
    fun theControlSocketPathStaysUnderTheUnixSocketLimit() {

        val longest = File("/data/user/10/pl.hejtownik.app.some.long.suffix/no_backup")
        val path = File(File(TorFiles.dataDir(longest), "data"), "ControlSocket").path
        assertEquals(true, path.length < 100, "$path is ${path.length} long")
    }
}
