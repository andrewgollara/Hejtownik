package pl.hejtownik.android.route

import java.io.Closeable
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

data class SocksRequest(val addressType: Int, val host: String, val port: Int)

open class HttpStub : Closeable {
    protected val server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    val port: Int get() = server.localPort
    private val accepted = AtomicInteger()
    val accepts: Int get() = accepted.get()
    val heads = CopyOnWriteArrayList<String>()

    init {
        Thread({
            while (!server.isClosed) {
                val socket = try {
                    server.accept()
                } catch (_: Exception) {
                    return@Thread
                }
                accepted.incrementAndGet()
                Thread({ serve(socket) }, "http-stub-conn").apply { isDaemon = true }.start()
            }
        }, "http-stub").apply { isDaemon = true }.start()
    }

    protected open fun serve(socket: Socket) = socket.use { serveHttp(it.getInputStream(), it.getOutputStream()) }

    protected fun serveHttp(input: InputStream, output: OutputStream) {
        try {
            while (true) {
                val head = readHead(input) ?: return
                heads += head
                val path = head.lineSequence().first().split(' ').getOrElse(1) { "/" }
                val response = if (path == "/redirect") {
                    "HTTP/1.1 302 Found\r\nLocation: /target\r\nContent-Length: 0\r\n\r\n"
                } else {
                    "HTTP/1.1 200 OK\r\nContent-Length: 2\r\nContent-Type: video/mp4\r\n\r\nok"
                }
                output.write(response.toByteArray())
                output.flush()
            }
        } catch (_: Exception) {

        }
    }

    private fun readHead(input: InputStream): String? {
        val text = StringBuilder()
        while (!text.endsWith("\r\n\r\n")) {
            val b = input.read()
            if (b < 0) return null
            text.append(b.toChar())
        }
        return text.toString()
    }

    override fun close() = server.close()
}

class Socks5Stub : HttpStub() {
    val connects = CopyOnWriteArrayList<SocksRequest>()

    @Volatile var dropAfterConnect = false

    override fun serve(socket: Socket) = socket.use {
        val input = it.getInputStream()
        val output = it.getOutputStream()
        try {
            check(input.read() == 5) { "not SOCKS5" }
            repeat(input.read()) { input.read() }
            output.write(byteArrayOf(5, 0))
            output.flush()
            check(input.read() == 5)
            check(input.read() == 1) { "only CONNECT" }
            input.read()
            val type = input.read()
            val host = when (type) {
                1 -> ByteArray(4).also { b -> input.readFully(b) }.joinToString(".") { b -> (b.toInt() and 0xff).toString() }
                3 -> String(ByteArray(input.read()).also { b -> input.readFully(b) })
                4 -> ByteArray(16).also { b -> input.readFully(b) }.joinToString(":") { b -> (b.toInt() and 0xff).toString(16) }
                else -> error("address type $type")
            }
            val port = (input.read() shl 8) or input.read()
            connects += SocksRequest(type, host, port)
            output.write(byteArrayOf(5, 0, 0, 1, 0, 0, 0, 0, 0, 0))
            output.flush()
            if (dropAfterConnect) return@use
            serveHttp(input, output)
        } catch (_: Exception) {

        }
    }

    private fun InputStream.readFully(into: ByteArray) {
        var read = 0
        while (read < into.size) {
            val n = read(into, read, into.size - read)
            check(n >= 0)
            read += n
        }
    }
}
