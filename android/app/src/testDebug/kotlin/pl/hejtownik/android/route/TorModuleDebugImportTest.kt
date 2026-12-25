package pl.hejtownik.android.route

import pl.hejtownik.tor.TorModulePin
import pl.hejtownik.tor.TorModulePinTable
import pl.hejtownik.tor.TorModuleStore
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TorModuleDebugImportTest {
    private lateinit var base: File
    private lateinit var dir: File
    private lateinit var store: TorModuleStore

    private val payload = ByteArray(10_000) { (it % 211).toByte() }
    private val table = TorModulePinTable(
        "1.0.0",
        listOf(TorModulePin("x86_64", MessageDigest.getInstance("SHA-256").digest(payload).joinToString("") { "%02x".format(it) }, payload.size.toLong())),
    )

    @BeforeTest
    fun setUp() {
        base = Files.createTempDirectory("tor-import-test").toFile()
        dir = File(base, "files/$TOR_MODULE_IMPORT_DIR").also { it.mkdirs() }
        store = TorModuleStore(File(base, "no_backup/tor-module"), "1.0.0")
    }

    @AfterTest
    fun tearDown() {
        base.walkBottomUp().forEach { it.setWritable(true); it.delete() }
    }

    @Test
    fun aStagedFileThatIsExactlyThePinnedModuleIsInstalledAndConsumed() {
        File(dir, "libtor.so").writeBytes(payload)

        assertEquals("Installed", importFromLocalFile(dir, store, table, listOf("x86_64")))

        assertTrue(payload.contentEquals(store.libraryFile.readBytes()))
        assertFalse(File(dir, "libtor.so").exists(), "the staged copy is deleted")
        assertEquals("Installed", File(dir, TOR_MODULE_IMPORT_RESULT).readText().trim())
    }

    @Test
    fun aStagedFileThatIsNotThePinnedModuleIsRefusedLikeADownloadWould() {
        File(dir, "libtor.so").writeBytes(payload.copyOf().also { it[3] = 0 })

        assertEquals("WrongDigest", importFromLocalFile(dir, store, table, listOf("x86_64")))

        assertFalse(store.libraryFile.exists())
        assertFalse(File(dir, "libtor.so").exists())
    }

    @Test
    fun aPhoneWithoutAPinnedAbiInstallsNothing() {
        File(dir, "libtor.so").writeBytes(payload)

        assertEquals("UnsupportedAbi", importFromLocalFile(dir, store, table, listOf("x86", "mips")))

        assertFalse(store.libraryFile.exists())
    }

    @Test
    fun theDebugBaseUrlIsEmptyUnlessAPropertyWasGiven() {

        val given = pl.hejtownik.android.BuildConfig.TOR_MODULE_BASE_URL
        assertEquals(given.ifBlank { null }, debugBaseUrlOverride())
    }
}
