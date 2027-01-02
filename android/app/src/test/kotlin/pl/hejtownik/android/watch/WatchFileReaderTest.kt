package pl.hejtownik.android.watch

import pl.hejtownik.core.watch.WatchLimits
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

class WatchFileReaderTest {

    @Test
    fun aSmallFileIsReadAsUtf8() = runBlocking<Unit> {
        val file = assertIs<WatchFile.Text>(readWatchFile { ByteArrayInputStream("zażółć gęślą".encodeToByteArray()) })
        assertEquals("zażółć gęślą", file.text)
    }

    @Test
    fun theLimitItselfIsStillRead() = runBlocking<Unit> {
        val file = readWatchFile { ByteArrayInputStream(ByteArray(WatchLimits.MAX_IMPORT_BYTES) { 'a'.code.toByte() }) }
        assertIs<WatchFile.Text>(file)
    }

    @Test
    fun aBiggerFileIsTooBigAndNeverReadToTheEnd() = runBlocking<Unit> {
        var served = 0L
        val endless = object : InputStream() {
            override fun read(): Int {
                served++
                return 'a'.code
            }

            override fun read(b: ByteArray, off: Int, len: Int): Int {
                served += len
                b.fill('a'.code.toByte(), off, off + len)
                return len
            }
        }
        assertEquals(WatchFile.TooBig, readWatchFile { endless })
        assertTrue(served <= WatchLimits.MAX_IMPORT_BYTES + 4096L, "at most one chunk past the limit was read: $served")
    }

    @Test
    fun noStreamOrAFailingStreamIsUnreadable() = runBlocking<Unit> {
        assertEquals(WatchFile.Unreadable, readWatchFile { null })
        assertEquals(WatchFile.Unreadable, readWatchFile { object : InputStream() { override fun read(): Int = throw IOException("x") } })
        assertEquals(WatchFile.Unreadable, readWatchFile { throw SecurityException("no permission") })
    }

    @Test
    fun theResultPrintsNoText() {
        assertFalse("tajne" in WatchFile.Text("tajne").toString())
    }

    private class StuckStream : InputStream() {
        val reading = CountDownLatch(1)
        val closed = CountDownLatch(1)

        override fun read(): Int = block()

        override fun read(b: ByteArray, off: Int, len: Int): Int = block()

        private fun block(): Int {
            reading.countDown()
            closed.await(10, TimeUnit.SECONDS)
            throw IOException("closed")
        }

        override fun close() = closed.countDown()
    }

    @Test
    fun aProviderThatNeverAnswersIsGivenUpOnAndItsStreamIsClosed() = runBlocking<Unit> {
        val stuck = StuckStream()
        assertEquals(WatchFile.Unreadable, readWatchFile(timeoutMillis = 150) { stuck })
        assertTrue(stuck.closed.await(2, TimeUnit.SECONDS), "the stuck read was freed by closing the stream")
    }

    @Test
    fun aCancelledCallerGetsTheCancellationNotAnUnreadableFile() = runBlocking<Unit> {
        val stuck = StuckStream()
        val call = async(start = CoroutineStart.UNDISPATCHED) { readWatchFile { stuck } }
        assertTrue(stuck.reading.await(2, TimeUnit.SECONDS))
        call.cancel()
        assertFailsWith<CancellationException> { call.await() }
        assertTrue(stuck.closed.await(2, TimeUnit.SECONDS))
    }
}
