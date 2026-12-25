package pl.hejtownik.android.route

import okhttp3.Call
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import pl.hejtownik.core.platform.defaultUserAgent
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit

class OkHttpTorModuleTransport(
    private val addresses: TorDownloadAddressPolicy,
    private val client: OkHttpClient = defaultClient(),
) : TorModuleTransport {

    override fun get(url: String): TorModuleResponse {

        if (!addresses.allows(url)) throw IOException("address refused")
        val parsed = url.toHttpUrlOrNull() ?: throw IOException("not an address")
        val request = Request.Builder()
            .url(parsed)
            .header("Accept-Encoding", "identity")
            .header("User-Agent", defaultUserAgent())
            .get()
            .build()
        val call = client.newCall(request)
        return OkHttpModuleResponse(call, call.execute())
    }

    private class OkHttpModuleResponse(private val call: Call, private val response: Response) : TorModuleResponse {
        override val status: Int get() = response.code
        override val contentLength: Long get() = response.header("Content-Length")?.trim()?.toLongOrNull() ?: -1L
        override fun header(name: String): String? = response.header(name)
        override val body: InputStream get() = response.body.byteStream()

        override fun close() {

            call.cancel()
            response.close()
        }
    }

    companion object {
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .callTimeout(10, TimeUnit.MINUTES)
            .build()
    }
}
