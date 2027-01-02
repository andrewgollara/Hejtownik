package pl.hejtownik.android.watch

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeout
import pl.hejtownik.core.watch.WatchLimits
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.cancellation.CancellationException

sealed interface WatchFile {
    class Text(val text: String) : WatchFile {
        override fun toString(): String = "Text(redacted)"
    }

    data object TooBig : WatchFile

    data object Unreadable : WatchFile
}

suspend fun readWatchFile(timeoutMillis: Long = READ_TIMEOUT_MILLIS, open: () -> InputStream?): WatchFile {
    val opened = AtomicReference<InputStream?>()
    val read = readers.async { readBounded(open, opened) }
    return try {
        withTimeout(timeoutMillis) { read.await() }
    } catch (_: TimeoutCancellationException) {
        WatchFile.Unreadable
    } finally {
        if (read.isActive) {
            read.cancel()
            try {
                opened.get()?.close()
            } catch (_: Exception) {

            }
        }
    }
}

private val readers = CoroutineScope(SupervisorJob() + Dispatchers.IO)

private fun readBounded(open: () -> InputStream?, opened: AtomicReference<InputStream?>): WatchFile {
    val limit = WatchLimits.MAX_IMPORT_BYTES
    return try {
        val stream = open() ?: return WatchFile.Unreadable
        opened.set(stream)
        stream.use {
            val buffer = ByteArrayOutputStream()
            val chunk = ByteArray(CHUNK)
            while (buffer.size() <= limit) {
                val read = it.read(chunk, 0, minOf(chunk.size, limit + 1 - buffer.size()))
                if (read < 0) break
                buffer.write(chunk, 0, read)
            }
            if (buffer.size() > limit) WatchFile.TooBig else WatchFile.Text(buffer.toString(Charsets.UTF_8.name()))
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        WatchFile.Unreadable
    }
}

private const val CHUNK = 4096
private const val READ_TIMEOUT_MILLIS = 10_000L
