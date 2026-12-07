package pl.hejtownik.android.mediasave

import java.io.ByteArrayOutputStream
import java.io.OutputStream

class FakeBody(
    private val bytes: ByteArray,
    override val contentType: String?,
    override val contentLength: Long? = bytes.size.toLong(),
    private val chunk: Int = 4,
    private val failAfter: Int? = null,
    private val failWith: Throwable? = null,
    private val beforeRead: suspend () -> Unit = {},
) : MediaBody {
    private var position = 0

    override suspend fun read(buffer: ByteArray): Int {
        beforeRead()
        if (failAfter != null && position >= failAfter) throw failWith ?: java.io.IOException("connection lost")
        if (position >= bytes.size) return -1
        val n = minOf(chunk, buffer.size, bytes.size - position)
        bytes.copyInto(buffer, 0, position, position + n)
        position += n
        return n
    }
}

class FakeFetcher(private val body: FakeBody? = null, private val failure: MediaFetchException? = null) : MediaFetcher {
    val requested = mutableListOf<String>()

    override suspend fun <T> open(url: String, block: suspend (MediaBody) -> T): T {
        requested += url
        failure?.let { throw it }
        return block(checkNotNull(body))
    }
}

class FakeGallery(private val failOnCreate: Boolean = false, private val failOnWrite: Boolean = false) : MediaGallery {
    class Entry(val name: String, val mime: String, val kind: MediaKind) : GalleryEntry {
        val bytes = ByteArrayOutputStream()
        var committed = false
        var aborted = false
        var failWrites = false
        override val output: OutputStream get() = if (failWrites) FailingStream() else bytes
        override fun commit(): String = "content://fake/${name}".also { committed = true }
        override fun abort() { aborted = true }
    }

    val entries = mutableListOf<Entry>()

    override suspend fun create(name: String, mime: String, kind: MediaKind): GalleryEntry {
        if (failOnCreate) throw MediaGalleryException("no space")
        return Entry(name, mime, kind).also { it.failWrites = failOnWrite; entries += it }
    }
}

class FailingStream : OutputStream() {
    override fun write(b: Int) = throw java.io.IOException("disk full")
}
