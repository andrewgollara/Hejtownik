package pl.hejtownik.android.route

import pl.hejtownik.tor.TorModuleCheck
import pl.hejtownik.tor.TorModulePin
import pl.hejtownik.tor.TorModulePinTable
import pl.hejtownik.tor.TorModuleStore
import pl.hejtownik.tor.TorNativeLoad
import pl.hejtownik.tor.TorNativeLoader
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HttpTorModuleInstallerTest {
    private lateinit var base: File
    private lateinit var root: File

    private val payload = ByteArray(300_000) { (it * 17 % 251).toByte() }
    private val pin = TorModulePin("arm64-v8a", sha256(payload), payload.size.toLong())
    private val table = TorModulePinTable("0.4.9.18.1", listOf(pin, TorModulePin("x86_64", "a".repeat(64), 1000)))
    private val first = "https://github.com/owner/repo/releases/download/v9/hejtownik-tor-0.4.9.18.1-arm64-v8a.so"
    private val cdn = "https://objects.githubusercontent.com/github-production-release-asset/42?sig=abc"

    private fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    @BeforeTest
    fun setUp() {
        base = Files.createTempDirectory("tor-installer-test").toFile()
        root = File(base, "no_backup/tor-module")
    }

    @AfterTest
    fun tearDown() {
        base.walkBottomUp().forEach { it.setWritable(true); it.delete() }
    }

    private class Response(
        override val status: Int = 200,
        private val headers: Map<String, String> = emptyMap(),
        bytes: ByteArray = ByteArray(0),
        override val contentLength: Long = bytes.size.toLong(),
        stream: InputStream? = null,
    ) : TorModuleResponse {
        var closed = false
        var bytesRead = 0L
        private val inner = stream ?: ByteArrayInputStream(bytes)
        override fun header(name: String): String? = headers.entries.firstOrNull { it.key.equals(name, true) }?.value
        override val body: InputStream = object : InputStream() {
            override fun read(): Int = inner.read().also { if (it >= 0) bytesRead++ }
            override fun read(b: ByteArray, off: Int, len: Int): Int = inner.read(b, off, len).also { if (it > 0) bytesRead += it }
        }
        override fun close() {
            closed = true
        }
    }

    private class Script : TorModuleTransport {
        val requested = mutableListOf<String>()
        val answers = mutableMapOf<String, () -> TorModuleResponse>()
        val responses = mutableListOf<Response>()
        override fun get(url: String): TorModuleResponse {
            requested += url
            val make = answers[url] ?: throw IOException("no answer scripted for $url")
            return make().also { if (it is Response) responses += it }
        }
    }

    private fun installer(script: Script, abis: List<String> = listOf("arm64-v8a"), store: TorModuleStore = TorModuleStore(root, "0.4.9.18.1")) =
        HttpTorModuleInstaller(store, table, abis, script, assetUrl = { first }, addresses = TorDownloadAddressPolicy())

    private fun moduleFiles() = File(root, "0.4.9.18.1").listFiles()?.map { it.name }?.sorted().orEmpty()

    private fun okAnswer() = Response(bytes = payload)



    @Test
    fun theHappyPathThroughOneRedirectInstallsTheReadOnlyModuleAndReportsProgress() {
        val script = Script().apply {
            answers[first] = { Response(302, mapOf("Location" to cdn)) }
            answers[cdn] = { okAnswer() }
        }
        val seen = mutableListOf<Pair<Long, Long>>()

        val outcome = installer(script).install { read, total -> seen += read to total }

        assertEquals(TorInstallOutcome.Installed, outcome)
        assertEquals(listOf(first, cdn), script.requested)
        val store = TorModuleStore(root, "0.4.9.18.1")
        assertEquals(TorModuleCheck.Ok, store.check(pin))
        assertTrue(payload.contentEquals(store.libraryFile.readBytes()))
        assertFalse(store.libraryFile.canWrite(), "read-only")
        assertEquals(listOf("libtor.so"), moduleFiles(), "no temp file is left")
        assertTrue(script.responses.all { it.closed }, "every response is closed")
        assertEquals(0L to payload.size.toLong(), seen.first())
        assertEquals(payload.size.toLong() to payload.size.toLong(), seen.last())
        assertTrue(seen.zipWithNext().all { (a, b) -> b.first >= a.first }, "progress never goes back")
    }

    @Test
    fun aRelativeLocationIsResolvedAgainstTheCurrentAddress() {
        val script = Script().apply {
            answers[first] = { Response(301, mapOf("location" to "/owner/repo/releases/download/v9/other.so")) }
            answers["https://github.com/owner/repo/releases/download/v9/other.so"] = { okAnswer() }
        }
        assertEquals(TorInstallOutcome.Installed, installer(script).install { _, _ -> })
    }



    @Test
    fun aPhoneWithoutAPinRequestsNothing() {
        val script = Script()
        assertEquals(TorInstallOutcome.UnsupportedPhone, installer(script, abis = listOf("riscv64", "mips")).install { _, _ -> })
        assertEquals(emptyList(), script.requested)
        assertFalse(root.exists() && root.list().orEmpty().isNotEmpty())
    }

    @Test
    fun theAbiIsTheFirstOfTheListThatHasAPin() {
        val script = Script().apply { answers[first] = { okAnswer() } }
        assertEquals(TorInstallOutcome.Installed, installer(script, abis = listOf("riscv64", "arm64-v8a", "x86_64")).install { _, _ -> })
    }

    @Test
    fun aRedirectToPlainHttpIsNeverRequested() {
        val script = Script().apply {
            answers[first] = { Response(302, mapOf("Location" to "http://objects.githubusercontent.com/x")) }
            answers["http://objects.githubusercontent.com/x"] = { okAnswer() }
        }
        assertEquals(TorInstallOutcome.Failed(TorInstallFailure.AddressRefused), installer(script).install { _, _ -> })
        assertEquals(listOf(first), script.requested, "the http hop was not requested")
        assertEquals(emptyList(), moduleFiles())
        assertTrue(script.responses.all { it.closed })
    }

    @Test
    fun everyKindOfForeignRedirectIsRefusedAndNeverRequested() {
        for (target in listOf(
            "https://evil.example/hejtownik.so",
            "https://github.com@evil.example/x",
            "https://user:pw@objects.githubusercontent.com/x",
            "https://objects.githubusercontent.com:8443/x",
            "https://127.0.0.1/x",
            "https://githubusercontent.com/x",
        )) {
            val script = Script().apply {
                answers[first] = { Response(307, mapOf("Location" to target)) }
                answers[target] = { okAnswer() }
            }
            assertEquals(TorInstallOutcome.Failed(TorInstallFailure.AddressRefused), installer(script).install { _, _ -> }, target)
            assertEquals(listOf(first), script.requested, target)
        }
        assertEquals(emptyList(), moduleFiles())
    }

    @Test
    fun aFirstAddressThatIsNotAllowedIsNeverRequested() {
        val script = Script()
        val bad = HttpTorModuleInstaller(TorModuleStore(root, "0.4.9.18.1"), table, listOf("arm64-v8a"), script, assetUrl = { "http://github.com/x" })
        assertEquals(TorInstallOutcome.Failed(TorInstallFailure.AddressRefused), bad.install { _, _ -> })
        assertEquals(emptyList(), script.requested)
    }

    @Test
    fun tooManyRedirectsAndARedirectWithoutALocationFailCalmly() {
        val loop = Script().apply { answers[first] = { Response(302, mapOf("Location" to first)) } }
        assertEquals(TorInstallOutcome.Failed(TorInstallFailure.NetworkFailed), installer(loop).install { _, _ -> })
        assertEquals(6, loop.requested.size, "the first address and five redirects, then it is cut")
        val none = Script().apply { answers[first] = { Response(302) } }
        assertEquals(TorInstallOutcome.Failed(TorInstallFailure.NetworkFailed), installer(none).install { _, _ -> })
    }



    @Test
    fun aContentLengthThatIsNotThePinnedLengthIsRefusedBeforeTheBodyIsRead() {
        val script = Script().apply { answers[first] = { Response(bytes = payload, contentLength = payload.size + 1L) } }
        assertEquals(TorInstallOutcome.Failed(TorInstallFailure.BadSize), installer(script).install { _, _ -> })
        assertEquals(0L, script.responses.single().bytesRead, "the body was never read")
        assertEquals(emptyList(), moduleFiles())
    }

    @Test
    fun aBodyShorterThanPinnedWithoutAContentLengthIsBadSize() {
        val script = Script().apply { answers[first] = { Response(bytes = payload.copyOf(payload.size - 5), contentLength = -1) } }
        assertEquals(TorInstallOutcome.Failed(TorInstallFailure.BadSize), installer(script).install { _, _ -> })
        assertEquals(emptyList(), moduleFiles())
    }

    @Test
    fun moreBytesThanPinnedStopTheReadAtTheCap() {
        val big = payload + ByteArray(5_000_000) { 7 }
        val script = Script().apply { answers[first] = { Response(bytes = big, contentLength = -1) } }
        assertEquals(TorInstallOutcome.Failed(TorInstallFailure.BadSize), installer(script).install { _, _ -> })
        assertTrue(script.responses.single().bytesRead < payload.size + 200_000, "read ${script.responses.single().bytesRead} bytes of ${big.size}: the cap must stop it")
        assertEquals(emptyList(), moduleFiles())
    }

    @Test
    fun theRightLengthWithTheWrongDigestIsRefusedAndRemoved() {
        val tampered = payload.copyOf().also { it[1000] = (it[1000] + 1).toByte() }
        val script = Script().apply { answers[first] = { Response(bytes = tampered) } }
        assertEquals(TorInstallOutcome.Failed(TorInstallFailure.BadDigest), installer(script).install { _, _ -> })
        assertEquals(emptyList(), moduleFiles())
        assertEquals(TorModuleCheck.Missing, TorModuleStore(root, "0.4.9.18.1").check(pin))
    }

    @Test
    fun aBadDownloadDoesNotTouchAnEarlierGoodInstall() {
        val good = Script().apply { answers[first] = { okAnswer() } }
        assertEquals(TorInstallOutcome.Installed, installer(good).install { _, _ -> })
        val bad = Script().apply { answers[first] = { Response(bytes = ByteArray(payload.size) { 1 }) } }
        assertEquals(TorInstallOutcome.Failed(TorInstallFailure.BadDigest), installer(bad).install { _, _ -> })
        assertEquals(TorModuleCheck.Ok, TorModuleStore(root, "0.4.9.18.1").check(pin))
        assertEquals(listOf("libtor.so"), moduleFiles())
    }



    @Test
    fun aMissingAssetIsNotPublishedAndOtherStatusesAreNetworkFailures() {
        assertEquals(
            TorInstallOutcome.Failed(TorInstallFailure.NotPublished),
            installer(Script().apply { answers[first] = { Response(404) } }).install { _, _ -> },
        )
        for (status in listOf(403, 429, 500, 503, 204, 206)) {
            assertEquals(
                TorInstallOutcome.Failed(TorInstallFailure.NetworkFailed),
                installer(Script().apply { answers[first] = { Response(status, bytes = payload) } }).install { _, _ -> },
                "status $status",
            )
        }
        assertEquals(emptyList(), moduleFiles())
    }

    @Test
    fun noAnswerAtAllAndAStreamThatBreaksAreNetworkFailuresWithNothingLeftBehind() {
        assertEquals(TorInstallOutcome.Failed(TorInstallFailure.NetworkFailed), installer(Script()).install { _, _ -> })
        val breaking = object : InputStream() {
            var sent = 0
            override fun read(): Int = throw IOException("reset")
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (sent >= 100_000) throw IOException("connection reset")
                val n = minOf(len, 50_000)
                sent += n
                return n
            }
        }
        val script = Script().apply { answers[first] = { Response(stream = breaking, contentLength = payload.size.toLong()) } }
        assertEquals(TorInstallOutcome.Failed(TorInstallFailure.NetworkFailed), installer(script).install { _, _ -> })
        assertEquals(emptyList(), moduleFiles())
    }



    @Test
    fun cancellingBetweenChunksLeavesNothingAndClosesTheResponse() {
        lateinit var installer: HttpTorModuleInstaller
        val script = Script().apply {
            answers[first] = {
                Response(stream = object : InputStream() {
                    var reads = 0
                    override fun read(): Int = -1
                    override fun read(b: ByteArray, off: Int, len: Int): Int {
                        if (++reads == 2) installer.cancel()
                        val n = minOf(len, 10_000)
                        for (i in 0 until n) b[off + i] = 1
                        return n
                    }
                }, contentLength = payload.size.toLong())
            }
        }
        installer = installer(script)
        assertEquals(TorInstallOutcome.Cancelled, installer.install { _, _ -> })
        assertEquals(emptyList(), moduleFiles())
        assertTrue(script.responses.all { it.closed })
    }

    @Test
    fun cancellingWhileTheReadWaitsForTheNetworkClosesTheResponseAndEndsCancelled() {
        val blocked = CountDownLatch(1)
        val release = CountDownLatch(1)
        lateinit var response: Response
        val stream = object : InputStream() {
            override fun read(): Int = -1
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                blocked.countDown()

                if (!release.await(10, TimeUnit.SECONDS)) throw IOException("test timeout")
                throw IOException("socket closed")
            }
        }
        val script = Script().apply {
            answers[first] = { Response(stream = stream, contentLength = payload.size.toLong()).also { response = it } }
        }
        val installer = installer(script)
        var outcome: TorInstallOutcome? = null
        val worker = thread { outcome = installer.install { _, _ -> } }
        assertTrue(blocked.await(10, TimeUnit.SECONDS))
        installer.cancel()

        release.countDown()
        worker.join(10_000)
        assertEquals(TorInstallOutcome.Cancelled, outcome)
        assertTrue(response.closed, "cancel closes the open response")
        assertEquals(emptyList(), moduleFiles())
    }

    @Test
    fun aSecondInstallWhileOneRunsIsBusyAndTouchesNothing() {
        val entered = CountDownLatch(1)
        val proceed = CountDownLatch(1)
        val script = Script().apply {
            answers[first] = {
                entered.countDown()
                proceed.await(10, TimeUnit.SECONDS)
                okAnswer()
            }
        }
        val installer = installer(script)
        var firstOutcome: TorInstallOutcome? = null
        val worker = thread { firstOutcome = installer.install { _, _ -> } }
        assertTrue(entered.await(10, TimeUnit.SECONDS))
        assertEquals(TorInstallOutcome.Busy, installer.install { _, _ -> })
        assertEquals(1, script.requested.size, "the second call made no request")
        proceed.countDown()
        worker.join(10_000)
        assertEquals(TorInstallOutcome.Installed, firstOutcome)
    }

    @Test
    fun aCancelThatCameBeforeTheRunEndsItAtOnceAndOnlyOnce() {
        val script = Script().apply { answers[first] = { okAnswer() } }
        val installer = installer(script)
        installer.cancel()
        assertEquals(TorInstallOutcome.Cancelled, installer.install { _, _ -> })
        assertEquals(emptyList(), script.requested)
        assertEquals(TorInstallOutcome.Installed, installer.install { _, _ -> }, "the cancel is used up")
    }



    @Test
    fun noFailureLeavesAFileThatCouldBeLoadedAndTheLoaderIsNeverCalled() {
        val loads = mutableListOf<String>()
        val loader = TorNativeLoader { loads += it }
        val store = TorModuleStore(root, "0.4.9.18.1")
        val tampered = payload.copyOf().also { it[0] = (it[0] + 1).toByte() }
        val scripts = listOf(
            Script().apply { answers[first] = { Response(bytes = tampered) } },
            Script().apply { answers[first] = { Response(bytes = payload.copyOf(10), contentLength = -1) } },
            Script().apply { answers[first] = { Response(404) } },
            Script().apply { answers[first] = { Response(302, mapOf("Location" to "http://evil.example/x")) } },
        )
        for (script in scripts) {
            assertTrue(installer(script).install { _, _ -> } is TorInstallOutcome.Failed)
            assertEquals(TorNativeLoad.Missing, loader.load(store.libraryFile, pin))
        }
        assertEquals(emptyList(), loads, "nothing was loaded")
    }

    @Test
    fun afterASuccessfulInstallNothingIsLoadedYetAndTheVerifiedLoaderLoadsExactlyOnceWhenAsked() {
        val loads = mutableListOf<String>()
        val loader = TorNativeLoader { loads += it }
        val script = Script().apply { answers[first] = { okAnswer() } }
        assertEquals(TorInstallOutcome.Installed, installer(script).install { _, _ -> })
        assertEquals(emptyList(), loads, "installing loads nothing")
        assertEquals(TorNativeLoad.Loaded, loader.load(TorModuleStore(root, "0.4.9.18.1").libraryFile, pin))
        assertEquals(1, loads.size, "the recording fake works: one verified load, and only the loader's")
    }

    @Test
    fun theInstallerNeverLoadsAnything_onlyTheVerifiedLoaderMayAndItIsNotHere() {
        val appDir = File(checkNotNull(System.getProperty("user.dir")))
        val source = File(appDir, "src/github/kotlin/pl/hejtownik/android/route/HttpTorModuleInstaller.kt").readText()
        for (word in listOf("TorNativeLoader", "TorNativeLibrary", "System.load", "loadLibrary", "Runtime.getRuntime", "ProcessBuilder", "exec(")) {
            assertFalse(word in source, "the installer must not mention $word")
        }
    }



    @Test
    fun aSuccessfulInstallRemovesTheDirectoriesOfOlderModuleVersionsAndAFailureKeepsThem() {
        val old = File(root, "0.4.8.0").also { it.mkdirs() }
        File(old, "libtor.so").writeBytes(byteArrayOf(1, 2, 3))
        val failing = Script().apply { answers[first] = { Response(500) } }
        installer(failing).install { _, _ -> }
        assertTrue(File(old, "libtor.so").exists(), "an old module stays while the new one is not there")

        val good = Script().apply { answers[first] = { okAnswer() } }
        assertEquals(TorInstallOutcome.Installed, installer(good).install { _, _ -> })
        assertFalse(old.exists(), "the old version is removed after a verified install")
        assertEquals(listOf("0.4.9.18.1"), root.list().orEmpty().toList())
    }

    @Test
    fun theSecondHopIsCheckedToo_andAMultiHopChainThroughAllowedHostsInstalls() {
        val second = "https://release-assets.githubusercontent.com/a/b"
        for (bad in listOf("http://release-assets.githubusercontent.com/a/b", "https://evil.example/a/b", "https://user@release-assets.githubusercontent.com/a/b")) {
            val script = Script().apply {
                answers[first] = { Response(302, mapOf("Location" to cdn)) }
                answers[cdn] = { Response(302, mapOf("Location" to bad)) }
                answers[bad] = { okAnswer() }
            }
            assertEquals(TorInstallOutcome.Failed(TorInstallFailure.AddressRefused), installer(script).install { _, _ -> }, bad)
            assertEquals(listOf(first, cdn), script.requested, bad)
        }
        val chain = Script().apply {
            answers[first] = { Response(302, mapOf("Location" to cdn)) }
            answers[cdn] = { Response(307, mapOf("Location" to "/a/b")) }
            answers["https://objects.githubusercontent.com/a/b"] = { Response(302, mapOf("Location" to second)) }
            answers[second] = { okAnswer() }
        }
        assertEquals(TorInstallOutcome.Installed, installer(chain).install { _, _ -> })
        assertEquals(listOf(first, cdn, "https://objects.githubusercontent.com/a/b", second), chain.requested)
    }

    @Test
    fun aLongerBodyThanADeclaredCorrectContentLengthStillStopsAtTheCap() {
        val big = payload + ByteArray(5_000_000) { 7 }
        val script = Script().apply { answers[first] = { Response(bytes = big, contentLength = payload.size.toLong()) } }
        assertEquals(TorInstallOutcome.Failed(TorInstallFailure.BadSize), installer(script).install { _, _ -> })
        assertTrue(script.responses.single().bytesRead < payload.size + 200_000)
        assertTrue(script.responses.single().closed)
        assertEquals(emptyList(), moduleFiles())
    }
}
