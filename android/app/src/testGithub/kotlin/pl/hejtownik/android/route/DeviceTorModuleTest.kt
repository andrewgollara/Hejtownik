package pl.hejtownik.android.route

import pl.hejtownik.tor.TorModulePin
import pl.hejtownik.tor.TorModulePinTable
import pl.hejtownik.tor.TorModuleStore
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DeviceTorModuleTest {
    private lateinit var base: File
    private lateinit var root: File
    private lateinit var data: File

    private val payload = ByteArray(50_000) { (it * 7 % 251).toByte() }
    private val pin = TorModulePin("arm64-v8a", MessageDigest.getInstance("SHA-256").digest(payload).joinToString("") { "%02x".format(it) }, payload.size.toLong())
    private val table = TorModulePinTable("2.0.0", listOf(pin))

    @BeforeTest
    fun setUp() {
        base = Files.createTempDirectory("device-tor-module-test").toFile()
        root = File(base, "no_backup/tor-module")
        data = File(base, "no_backup/tor")
    }

    @AfterTest
    fun tearDown() {
        base.walkBottomUp().forEach { it.setWritable(true); it.delete() }
    }

    private fun device(abis: List<String> = listOf("arm64-v8a")) = DeviceTorModule(TorModuleStore(root, "2.0.0"), table, abis, data)

    private fun install() = TorModuleStore(root, "2.0.0").install(pin, ByteArrayInputStream(payload))

    private fun olderModule(version: String = "1.0.0") = File(root, version).also {
        it.mkdirs()
        File(it, "libtor.so").writeBytes(byteArrayOf(1, 2, 3))
        File(it, "libtor.so").setReadOnly()
    }

    @Test
    fun nothingOnThePhoneIsAbsentAndTheSizeIsThePinnedOne() {
        assertEquals(TorModuleOnDisk.Absent, device().inspect())
        assertEquals(payload.size.toLong(), device().pinnedSize)
    }

    @Test
    fun aPhoneWithoutAPinIsUnsupported() {
        assertEquals(TorModuleOnDisk.UnsupportedPhone, device(listOf("riscv64")).inspect())
        assertNull(device(listOf("riscv64")).pinnedSize)
    }

    @Test
    fun anInstalledModuleIsPresentAndAChangedOneIsDamaged() {
        install()
        assertEquals(TorModuleOnDisk.Present, device().inspect())
        val file = TorModuleStore(root, "2.0.0").libraryFile
        file.setWritable(true)
        file.writeBytes(payload.copyOf().also { it[5] = (it[5] + 1).toByte() })
        assertEquals(TorModuleOnDisk.Damaged, device().inspect(), "same length, other bytes")
        file.writeBytes(payload.copyOf(100))
        assertEquals(TorModuleOnDisk.Damaged, device().inspect(), "cut short")
    }

    @Test
    fun aModuleOfAnOlderVersionWithoutTheCurrentOneIsOutdated() {
        olderModule()
        assertEquals(TorModuleOnDisk.Outdated, device().inspect())
        install()
        assertEquals(TorModuleOnDisk.Present, device().inspect(), "the current module wins")
    }

    @Test
    fun anEmptyDirectoryOfAnotherVersionIsNotAModule() {
        File(root, "1.0.0").mkdirs()
        assertEquals(TorModuleOnDisk.Absent, device().inspect())
    }

    @Test
    fun removingDeletesTheModuleTheOlderOnesAndTheDataDirectoryEvenWhenReadOnly() {
        install()
        olderModule()
        File(data, "cached-certs").apply { parentFile.mkdirs(); writeText("consensus") }
        File(data, "keys").apply { mkdirs() }

        assertTrue(device().removeAll())

        assertFalse(File(root, "2.0.0").exists())
        assertFalse(File(root, "1.0.0").exists())
        assertFalse(data.exists())
        assertEquals(TorModuleOnDisk.Absent, device().inspect())
    }

    @Test
    fun removingWhenThereIsNothingIsFine() {
        assertTrue(device().removeAll())
    }

    @Test
    fun aSymbolicLinkInsideTheDirectoriesIsRemovedAndNeverFollowed() {
        val outside = File(base, "outside").also { it.mkdirs() }
        val precious = File(outside, "precious.txt").also { it.writeText("keep") }
        val link = File(data, "link")
        data.mkdirs()
        try {
            Files.createSymbolicLink(link.toPath(), outside.toPath())
        } catch (e: Exception) {
            org.junit.Assume.assumeNoException("symbolic links are not available here", e)
        }
        assertTrue(device().removeAll())
        assertTrue(precious.exists(), "what a link pointed to must survive")
        assertFalse(data.exists())
    }
}
