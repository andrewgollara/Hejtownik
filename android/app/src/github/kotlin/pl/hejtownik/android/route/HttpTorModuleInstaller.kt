package pl.hejtownik.android.route

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import pl.hejtownik.tor.TorModuleInstall
import pl.hejtownik.tor.TorModulePin
import pl.hejtownik.tor.TorModulePinTable
import pl.hejtownik.tor.TorModuleStore
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.net.URI
import java.net.URISyntaxException
import java.util.concurrent.atomic.AtomicBoolean

class TorDownloadAddressPolicy(private val debugAuthority: String? = null) {
    fun allows(url: String): Boolean {
        val uri = try {
            URI(url)
        } catch (_: URISyntaxException) {
            return false
        }
        if (uri.scheme?.lowercase() != "https") return false
        if (uri.rawUserInfo != null) return false
        val host = uri.host?.lowercase()?.takeIf { it.isNotEmpty() } ?: return false
        val parsed = url.toHttpUrlOrNull() ?: return false
        if (parsed.scheme != "https" || parsed.host != host || parsed.username.isNotEmpty() || parsed.password.isNotEmpty()) return false
        if (debugAuthority != null && uri.rawAuthority.equals(debugAuthority, ignoreCase = true)) return true
        if (uri.port != -1) return false
        return host == GITHUB_HOST || (host.endsWith(CDN_SUFFIX) && host.length > CDN_SUFFIX.length && !host.startsWith("."))
    }

    private companion object {
        const val GITHUB_HOST = "github.com"
        const val CDN_SUFFIX = ".githubusercontent.com"
    }
}

class HttpTorModuleInstaller(
    private val store: TorModuleStore,
    private val table: TorModulePinTable,
    private val supportedAbis: List<String>,
    private val transport: TorModuleTransport,
    private val assetUrl: (TorModulePin) -> String = { TorModuleSource.assetUrl(it, table) },
    private val addresses: TorDownloadAddressPolicy = TorDownloadAddressPolicy(),
) : TorModuleInstaller {

    private val running = AtomicBoolean(false)

    @Volatile
    private var cancelled = false

    @Volatile
    private var open: TorModuleResponse? = null

    override fun install(progress: (read: Long, total: Long) -> Unit): TorInstallOutcome {
        if (!running.compareAndSet(false, true)) return TorInstallOutcome.Busy
        try {
            return run(progress)
        } finally {
            open = null

            cancelled = false
            running.set(false)
        }
    }

    override fun cancel() {
        cancelled = true
        try {
            open?.close()
        } catch (_: Exception) {

        }
    }

    private fun run(progress: (Long, Long) -> Unit): TorInstallOutcome {
        val pin = table.forDevice(supportedAbis) ?: return TorInstallOutcome.UnsupportedPhone
        var url = assetUrl(pin)
        var hops = 0
        while (true) {
            if (cancelled) return TorInstallOutcome.Cancelled
            if (!addresses.allows(url)) return failed(TorInstallFailure.AddressRefused)
            val response = try {
                transport.get(url)
            } catch (_: IOException) {
                return if (cancelled) TorInstallOutcome.Cancelled else failed(TorInstallFailure.NetworkFailed)
            }
            open = response
            if (cancelled) response.close()
            val next = response.use { r ->
                when {
                    r.status in REDIRECTS -> {
                        val location = r.header("Location")?.trim().orEmpty()
                        val target = resolve(url, location) ?: return failed(TorInstallFailure.NetworkFailed)
                        if (++hops > MAX_REDIRECTS) return failed(TorInstallFailure.NetworkFailed)
                        target
                    }
                    r.status == 404 -> return failed(TorInstallFailure.NotPublished)
                    r.status != 200 -> return failed(TorInstallFailure.NetworkFailed)
                    else -> return download(r, pin, progress)
                }
            }
            open = null
            url = next
        }
    }

    private fun resolve(base: String, location: String): String? {
        if (location.isEmpty()) return null
        return try {
            URI(base).resolve(location).toString()
        } catch (_: URISyntaxException) {

            location
        } catch (_: IllegalArgumentException) {
            location
        }
    }

    private fun download(response: TorModuleResponse, pin: TorModulePin, progress: (Long, Long) -> Unit): TorInstallOutcome {
        if (response.contentLength >= 0 && response.contentLength != pin.size) return failed(TorInstallFailure.BadSize)
        progress(0, pin.size)
        val counting = CountingStream(response.body, pin.size, progress)
        val result = store.install(pin, counting) { cancelled }
        return when (result) {
            is TorModuleInstall.Installed -> {
                counting.finish()
                purgeOlderVersions()
                TorInstallOutcome.Installed
            }
            TorModuleInstall.WrongLength, TorModuleInstall.TooManyBytes -> failed(TorInstallFailure.BadSize)
            TorModuleInstall.WrongDigest -> failed(TorInstallFailure.BadDigest)
            TorModuleInstall.Cancelled -> TorInstallOutcome.Cancelled
            is TorModuleInstall.Failed -> if (cancelled) TorInstallOutcome.Cancelled else failed(TorInstallFailure.NetworkFailed)
        }
    }

    private fun purgeOlderVersions() {
        store.root.listFiles { f -> f.isDirectory && f.name != store.moduleVersion }.orEmpty().forEach { deleteTree(it) }
    }

    private fun failed(why: TorInstallFailure) = TorInstallOutcome.Failed(why)

    private class CountingStream(source: InputStream, private val total: Long, private val progress: (Long, Long) -> Unit) : FilterInputStream(source) {
        private var read = 0L
        private var reported = 0L

        override fun read(): Int {
            val b = guarded { super.read() }
            if (b >= 0) count(1)
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val n = guarded { super.read(b, off, len) }
            if (n > 0) count(n.toLong())
            return n
        }

        private fun count(n: Long) {
            read += n
            if (read - reported >= STEP) {
                reported = read
                progress(read, total)
            }
        }

        fun finish() {
            progress(read, total)
        }

        private inline fun <T> guarded(block: () -> T): T = try {
            block()
        } catch (e: IOException) {
            throw e
        } catch (e: RuntimeException) {
            throw IOException("the download stream failed", e)
        }
    }

    private companion object {
        const val MAX_REDIRECTS = 5
        const val STEP = 32L * 1024
        val REDIRECTS = setOf(301, 302, 303, 307, 308)
    }
}
