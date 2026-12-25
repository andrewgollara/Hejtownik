package pl.hejtownik.tor

import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.security.MessageDigest
import org.junit.Assume.assumeFalse
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class TorModuleStoreTest {
    private lateinit var root: File
    private lateinit var store: TorModuleStore

    @BeforeTest
    fun setUp() {

        assumeFalse("running as root", System.getProperty("user.name") == "root")
        root = Files.createTempDirectory("tor-module-test").toFile()
        store = TorModuleStore(root, "9.9.9.9")
    }

    @AfterTest
    fun tearDown() {
        root.walkBottomUp().forEach { it.setWritable(true); it.delete() }
    }

    private fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private val payload = ByteArray(200_000) { (it * 31 % 251).toByte() }
    private val pin = TorModulePin("x86_64", sha256(payload), payload.size.toLong())

    private fun moduleDirFiles() = File(root, "9.9.9.9").listFiles()?.map { it.name }?.sorted().orEmpty()

    @Test
    fun theHappyPathInstallsAReadOnlyFileWithTheExactBytesAndLeavesNothingElse() {
        val result = store.install(pin, ByteArrayInputStream(payload))

        assertIs<TorModuleInstall.Installed>(result)
        assertEquals(File(root, "9.9.9.9/libtor.so"), result.file)
        assertTrue(payload.contentEquals(result.file.readBytes()))
        assertFalse(result.file.canWrite(), "the installed module must be read-only (Android 14 refuses to load a writable file)")
        assertEquals(listOf("libtor.so"), moduleDirFiles())
        assertEquals(TorModuleCheck.Ok, store.check(pin))
    }

    @Test
    fun aShorterStreamIsWrongLengthAndLeavesNoFile() {
        val result = store.install(pin, ByteArrayInputStream(payload.copyOf(payload.size - 1)))

        assertEquals(TorModuleInstall.WrongLength, result)
        assertEquals(emptyList(), moduleDirFiles())
        assertEquals(TorModuleCheck.Missing, store.check(pin))
    }

    @Test
    fun moreBytesThanPinnedAbortsAtTheCapAndNeverReadsTheRest() {
        val endless = object : InputStream() {
            var served = 0L
            override fun read(): Int = 7
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                served += len
                return len
            }
        }

        val result = store.install(pin, endless)

        assertEquals(TorModuleInstall.TooManyBytes, result)
        assertTrue(endless.served < pin.size + 2 * 65_536, "stopped reading soon after the cap, read ${endless.served}")
        assertEquals(emptyList(), moduleDirFiles())
    }

    @Test
    fun rightLengthWrongBytesIsWrongDigestAndLeavesNoFile() {
        val tampered = payload.copyOf().also { it[1000] = (it[1000] + 1).toByte() }

        assertEquals(TorModuleInstall.WrongDigest, store.install(pin, ByteArrayInputStream(tampered)))
        assertEquals(emptyList(), moduleDirFiles())
    }

    @Test
    fun aFailingStreamIsAFailureAndLeavesNoFile() {
        val broken = object : InputStream() {
            var calls = 0
            override fun read(): Int = throw IOException("boom")
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (calls++ == 0) return 1000.also { b.fill(1, off, off + 1000) }
                throw IOException("boom")
            }
        }

        assertIs<TorModuleInstall.Failed>(store.install(pin, broken))
        assertEquals(emptyList(), moduleDirFiles())
    }

    @Test
    fun cancellingStopsTheCopyAndLeavesNoFile() {
        var reads = 0
        val result = store.install(pin, ByteArrayInputStream(payload), cancelled = { reads++ > 0 })

        assertEquals(TorModuleInstall.Cancelled, result)
        assertEquals(emptyList(), moduleDirFiles())
    }

    @Test
    fun theTempFileIsReadOnlyBeforeAnyContentIsWritten() {
        var modeWhenFirstByteWasRead: Boolean? = null
        val spy = object : InputStream() {
            val inner = ByteArrayInputStream(payload)
            override fun read(): Int = inner.read()
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (modeWhenFirstByteWasRead == null) {
                    val part = File(root, "9.9.9.9").listFiles { f -> f.name.endsWith(".part") }.orEmpty().single()
                    modeWhenFirstByteWasRead = !part.canWrite()
                }
                return inner.read(b, off, len)
            }
        }

        assertIs<TorModuleInstall.Installed>(store.install(pin, spy))
        assertEquals(true, modeWhenFirstByteWasRead, "the temp file must be marked read-only before the first byte is written")
    }

    @Test
    fun aLeftoverFromAnEarlierFailedRunIsClearedAndAnOldInstallIsReplaced() {
        File(root, "9.9.9.9").mkdirs()
        File(root, "9.9.9.9/libtor.so.dead.part").also { it.writeBytes(byteArrayOf(1, 2, 3)); it.setLastModified(0) }
        File(root, "9.9.9.9/libtor.so").writeBytes(byteArrayOf(9, 9, 9))

        assertIs<TorModuleInstall.Installed>(store.install(pin, ByteArrayInputStream(payload)))

        assertEquals(listOf("libtor.so"), moduleDirFiles())
        assertTrue(payload.contentEquals(File(root, "9.9.9.9/libtor.so").readBytes()))
    }

    @Test
    fun aFreshTempFileOfAnotherInstallerIsLeftAlone() {
        File(root, "9.9.9.9").mkdirs()
        val other = File(root, "9.9.9.9/libtor.so.other.part").also { it.writeBytes(byteArrayOf(1)) }

        assertIs<TorModuleInstall.Installed>(store.install(pin, ByteArrayInputStream(payload)))

        assertTrue(other.exists(), "a temp file younger than the stale limit may belong to an install in another process")
    }

    @Test
    fun twoInstallsInARowUseTheirOwnTempNames() {
        assertIs<TorModuleInstall.Installed>(store.install(pin, ByteArrayInputStream(payload)))
        assertIs<TorModuleInstall.Installed>(store.install(pin, ByteArrayInputStream(payload)))
        assertEquals(listOf("libtor.so"), moduleDirFiles())
    }

    @Test
    fun aModuleDirectoryThatCannotBeCreatedIsAFailureNotACrash() {
        File(root, "9.9.9.9").writeBytes(byteArrayOf(1))

        assertIs<TorModuleInstall.Failed>(store.install(pin, ByteArrayInputStream(payload)))
    }

    @Test
    fun aFailedInstallKeepsNothingOfAnEarlierGoodOneThatItReplaced() {

        assertIs<TorModuleInstall.Installed>(store.install(pin, ByteArrayInputStream(payload)))

        assertEquals(TorModuleInstall.WrongDigest, store.install(pin, ByteArrayInputStream(payload.copyOf().also { it[0] = 1 })))

        assertEquals(TorModuleCheck.Ok, store.check(pin))
    }

    @Test
    fun checkNamesEachWayAnInstalledFileCanBeWrong() {
        assertEquals(TorModuleCheck.Missing, store.check(pin))
        store.install(pin, ByteArrayInputStream(payload))
        val file = store.libraryFile

        file.setWritable(true)
        file.writeBytes(payload.copyOf().also { it[5] = 0 })
        assertEquals(TorModuleCheck.WrongDigest, store.check(pin))

        file.writeBytes(payload.copyOf(10))
        assertEquals(TorModuleCheck.WrongLength, store.check(pin))
    }

    @Test
    fun removeDeletesTheWholeModuleDirectoryEvenWhenTheFileIsReadOnly() {
        store.install(pin, ByteArrayInputStream(payload))

        assertTrue(store.remove())

        assertFalse(File(root, "9.9.9.9").exists())
        assertEquals(TorModuleCheck.Missing, store.check(pin))
        assertTrue(store.remove(), "removing what is not there is not a failure")
    }

    @Test
    fun theModuleVersionCannotEscapeTheRoot() {
        for (bad in listOf("", "..", "../x", "a/b", "a\\b", ".hidden")) {
            val failure = runCatching { TorModuleStore(root, bad) }.exceptionOrNull()
            assertIs<IllegalArgumentException>(failure, "'$bad' must be refused")
        }
    }
}
