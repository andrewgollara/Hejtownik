package pl.hejtownik.android.route

import java.io.Closeable
import java.io.IOException
import java.io.InputStream

interface TorModuleResponse : Closeable {
    val status: Int

    val contentLength: Long

    fun header(name: String): String?

    val body: InputStream
}

fun interface TorModuleTransport {
    fun get(url: String): TorModuleResponse
}
