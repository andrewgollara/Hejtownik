package pl.hejtownik.tor

import java.io.File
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

class TorNativeLoaderTest {
    private lateinit var dir: File
    private val loaded = mutableListOf<String>()
    private val fakeLoader = TorNativeLoader.Loader { loaded += it }

    private val payload = ByteArray(5000) { (it % 97).toByte() }
    private val pin = TorModulePin("x86_64", MessageDigest.getInstance("SHA-256").digest(payload).joinToString("") { "%02x".format(it) }, payload.size.toLong())

    @BeforeTest
    fun setUp() {
        assumeFalse("running as root", System.getProperty("user.name") == "root")
        dir = Files.createTempDirectory("tor-loader-test").toFile()
    }

    @AfterTest
    fun tearDown() {
        dir.walkBottomUp().forEach { it.setWritable(true); it.delete() }
    }

    private fun module(bytes: ByteArray = payload, readOnly: Boolean = true): File =
        File(dir, "libtor.so").also {
            it.setWritable(true)
            it.writeBytes(bytes)
            if (readOnly) it.setReadOnly()
        }

    @Test
    fun aVerifiedReadOnlyFileIsLoadedByItsCanonicalPath() {
        val file = module()
        val loader = TorNativeLoader(fakeLoader)

        assertEquals(TorNativeLoad.Loaded, loader.load(file, pin))

        assertEquals(listOf(file.canonicalPath), loaded)
        assertTrue(loader.isLoaded)
    }

    @Test
    fun nothingIsLoadedWhenTheFileIsMissingTheWrongSizeOrTheWrongBytes() {
        val loader = TorNativeLoader(fakeLoader)

        assertEquals(TorNativeLoad.Missing, loader.load(File(dir, "libtor.so"), pin))
        assertEquals(TorNativeLoad.WrongLength, loader.load(module(payload.copyOf(10)), pin))
        assertEquals(TorNativeLoad.WrongDigest, loader.load(module(payload.copyOf().also { it[7] = 99 }, readOnly = false), pin))

        assertEquals(emptyList(), loaded)
        assertFalse(loader.isLoaded)
    }

    @Test
    fun aWritableFileIsMadeReadOnlyBeforeTheDigestIsCheckedAndTheLoad() {
        val file = module(readOnly = false)
        assertTrue(file.canWrite())

        assertEquals(TorNativeLoad.Loaded, TorNativeLoader(fakeLoader).load(file, pin))

        assertFalse(file.canWrite(), "System.load of a writable file is refused by Android 14+, so the loader marks it read-only first")
    }

    @Test
    fun theDigestIsRecheckedOnEveryCallEvenAfterAnEarlierSuccess() {
        val file = module()
        val loader = TorNativeLoader(fakeLoader)
        assertEquals(TorNativeLoad.Loaded, loader.load(file, pin))

        file.setWritable(true)
        file.writeBytes(payload.copyOf().also { it[0] = 42 })

        assertEquals(TorNativeLoad.WrongDigest, loader.load(file, pin))
        assertEquals(1, loaded.size, "a changed file is never loaded a second time")
    }

    @Test
    fun anAlreadyLoadedModuleIsNotLoadedTwice() {
        val file = module()
        val loader = TorNativeLoader(fakeLoader)

        assertEquals(TorNativeLoad.Loaded, loader.load(file, pin))
        assertEquals(TorNativeLoad.Loaded, loader.load(file, pin))

        assertEquals(1, loaded.size)
    }

    @Test
    fun aLinkErrorIsReportedNotThrown() {
        val result = TorNativeLoader { throw UnsatisfiedLinkError("no good") }.load(module(), pin)

        assertIs<TorNativeLoad.LinkFailed>(result)
        assertEquals("no good", result.message)
    }

    @Test
    fun requireLoadedFailsUntilTheVerifiedLoadHappened() {
        val loader = TorNativeLoader(fakeLoader)
        val failure = runCatching { loader.requireLoaded() }.exceptionOrNull()
        assertIs<UnsatisfiedLinkError>(failure)

        loader.load(module(), pin)

        loader.requireLoaded()
    }
}
