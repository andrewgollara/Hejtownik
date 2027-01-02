package pl.hejtownik.android.route

import pl.hejtownik.android.stripKotlinComments
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NetworkStackGuardTest {

    private val appDir = File(checkNotNull(System.getProperty("user.dir"))).also {
        check(File(it, "build.gradle.kts").exists()) { "expected working dir android/app, got $it" }
    }
    private val repoRoot = checkNotNull(appDir.parentFile?.parentFile)

    private val roots = listOf(
        "android/app/src/main", "android/app/src/debug", "android/app/src/release", "android/app/src/github", "android/app/src/play",
        "android/designsystem/src/main",
        "core/src/commonMain", "core/src/androidMain", "core/src/jvmMain", "core/src/iosMain",
    )

    private val stacks = listOf(
        "OkHttp.create", "OkHttpClient.Builder", "OkHttpClient(", "HttpURLConnection", "openConnection",
        "WebView(", "ExoPlayer.Builder", "DownloadManager", "Socket(", "DatagramSocket(", "ServerSocket(",
        "HttpsURLConnection", ".openStream(", "InetAddress.getByName", "InetAddress.getAllByName", "MediaPlayer(", "MediaMetadataRetriever", "ImageLoader.Builder(", "ProxyController",
    ).map { it to Regex((if (it.first().isLetter()) "(?<![A-Za-z0-9_])" else "") + Regex.escape(it)) }

    private val routed = setOf(
        "core/src/androidMain/kotlin/pl/hejtownik/core/platform/Platform.android.kt",
        "core/src/androidMain/kotlin/pl/hejtownik/core/route/ApplyRoute.kt",
        "android/app/src/main/kotlin/pl/hejtownik/android/image/ImageHttpClient.kt",
        "android/app/src/main/kotlin/pl/hejtownik/android/route/RoutedPlayers.kt",
    )

    private val exceptions = mapOf(
        "core/src/jvmMain/kotlin/pl/hejtownik/core/platform/Platform.jvm.kt" to "the JVM target exists for tests and tooling only; it is not in any APK",
        "android/app/src/debug/kotlin/pl/hejtownik/android/messages/FakeMessagingEndpoint.kt" to "debug only: an engine that throws on every request",
        "android/app/src/main/kotlin/pl/hejtownik/android/image/AppImageLoader.kt" to "Coil's loader: its network fetcher is built from the httpClient lambda the app passes, which is routedImageEngine",
        "android/app/src/main/kotlin/pl/hejtownik/android/image/PickedImageLoader.kt" to "no network fetcher at all (serviceLoaderEnabled(false), content addresses only); pinned below",
        "android/app/src/main/kotlin/pl/hejtownik/android/login/AndroidWebLoginDriver.kt" to "WebView host: made only behind the WebViewGate (proxy override confirmed), not by applyRoute; pinned by WebViewLeakGuardTest",
        "android/app/src/main/kotlin/pl/hejtownik/android/ui/media/EmbedPlayer.kt" to "WebView host: made only behind the WebViewGate (proxy override confirmed), not by applyRoute; pinned by WebViewLeakGuardTest",
        "android/app/src/github/kotlin/pl/hejtownik/android/route/PlatformWebViewProxy.kt" to "the WebView proxy override: the one home of ProxyController, one SOCKS5 or HTTP-tunnel rule to the local tor, no direct entry; pinned by WebViewLeakGuardTest",
        "android/app/src/github/kotlin/pl/hejtownik/android/route/OkHttpTorModuleTransport.kt" to "the Tor module download: DIRECT by design, it runs before Tor can, on a tap after a consent text that says GitHub sees the IP; github flavor only",
        "android/app/src/main/kotlin/pl/hejtownik/android/route/proxy/ProxyRoute.kt" to "the external proxy's reachability probe: ONE plain TCP connect to the address the person entered (a literal IPv4 address, never a name), no bytes sent; it is the proxy itself, so it cannot go through the proxy; pinned below",
        "android/app/src/github/kotlin/pl/hejtownik/android/route/wg/GoTunnelBackend.kt" to "WireGuard: the one datagram that makes the server answer, sent only while the tunnel is up; pinned below",
    )

    private fun sources(): List<File> = roots.flatMap { root ->
        File(repoRoot, root).takeIf { it.isDirectory }?.walkTopDown()?.filter { it.isFile && it.extension == "kt" }?.toList().orEmpty()
    }

    private fun File.relative() = relativeTo(repoRoot).invariantSeparatorsPath

    private fun File.namedStacks(): List<String> {
        val code = stripKotlinComments(readText())
        return stacks.filter { (_, pattern) -> pattern.containsMatchIn(code) }.map { it.first }
    }


    @Test
    fun theProxyProbeIsOneTcpConnectToTheEnteredLiteralAddressAndNothingElse() {
        val code = stripKotlinComments(File(repoRoot, "android/app/src/main/kotlin/pl/hejtownik/android/route/proxy/ProxyRoute.kt").readText())
        assertEquals(1, Regex("""(?<![A-Za-z])Socket\(""").findAll(code).count(), "exactly one socket")
        assertEquals(1, Regex("""\.connect\(""").findAll(code).count(), "exactly one connect")
        assertTrue("InetAddress.getByAddress(" in code && !Regex("""InetAddress\.getBy(Name|AllByName)\(""").containsMatchIn(code), "an address literal turned into an address without a lookup")
        for (word in listOf("getOutputStream", "getInputStream", "outputStream", "inputStream", "OkHttp", "URL(", "HttpURLConnection", "openConnection", "DatagramSocket")) {
            assertTrue(word !in code, "the probe must not use $word")
        }
    }

    @Test
    fun everyFileThatNamesANetworkStackIsOnTheAllowList() {
        val files = sources()
        assertTrue(files.size > 100, "the scan must reach the sources: found ${files.size}")
        val found = files.filter { it.namedStacks().isNotEmpty() }.associate { it.relative() to it.namedStacks() }
        val allowed = routed + exceptions.keys
        val unlisted = found.filterKeys { it !in allowed }
        assertEquals(emptyMap(), unlisted, "a network stack outside the allow-list: route it through applyRoute (core, route package) and list the file here")
    }

    @Test
    fun theAllowListHasNoStaleEntries() {
        val files = sources().associateBy { it.relative() }
        for (path in routed + exceptions.keys) {
            val file = files[path]
            assertTrue(file != null, "$path is on the allow-list but is not a source file any more")
            assertTrue(file.namedStacks().isNotEmpty(), "$path no longer names a network stack: take it off the allow-list")
        }
    }

    @Test
    fun everyRoutedFileReallyCallsApplyRoute() {
        val files = sources().associateBy { it.relative() }
        for (path in routed) {
            val code = stripKotlinComments(checkNotNull(files[path]) { path }.readText())
            assertTrue("applyRoute(" in code || path.endsWith("ApplyRoute.kt"), "$path is listed as routed but never calls applyRoute(")
        }
        val helper = stripKotlinComments(checkNotNull(files["core/src/androidMain/kotlin/pl/hejtownik/core/route/ApplyRoute.kt"]).readText())
        assertTrue("fun OkHttpClient.Builder.applyRoute(" in helper, "the helper itself must stay in core androidMain")
    }

    @Test
    fun aRoutedFileRoutesEveryStackItBuilds() {

        val constructions = Regex("""OkHttp\.create|OkHttpClient\.Builder\(\)|OkHttpClient\(""")
        val files = sources().associateBy { it.relative() }
        for (path in routed.filterNot { it.endsWith("ApplyRoute.kt") }) {
            val code = stripKotlinComments(checkNotNull(files[path]).readText())
            val built = constructions.findAll(code).count()
            val routedCount = Regex("""\bapplyRoute\(""").findAll(code).count()
            assertTrue(built in 1..routedCount, "$path builds $built network clients but calls applyRoute() $routedCount times")
        }
    }

    @Test
    fun noStackIsFedByAForgottenRoute() {

        val call = Regex("""\b(coreModule|createHttpClientEngine)\(""")
        for (file in sources().filter { it.relative().startsWith("android/") }) {
            val code = stripKotlinComments(file.readText())
            for (match in call.findAll(code)) {
                var depth = 1
                var i = match.range.last + 1
                while (i < code.length && depth > 0) {
                    if (code[i] == '(') depth++ else if (code[i] == ')') depth--
                    i++
                }
                assertTrue("route" in code.substring(match.range.last + 1, i), "${file.relative()}: ${match.value} must be given the route")
            }
        }
    }

    @Test
    fun thePickedImageLoaderHasNoNetworkFetcherAndThePlayersFollowTheRouteEpoch() {
        val picked = stripKotlinComments(File(repoRoot, "android/app/src/main/kotlin/pl/hejtownik/android/image/PickedImageLoader.kt").readText())
        assertTrue(".serviceLoaderEnabled(false)" in picked, "Coil must not register the unrouted network fetcher by itself")
        for (name in listOf("FilmPlayer.kt", "VideoPlayer.kt")) {
            val code = stripKotlinComments(File(repoRoot, "android/app/src/main/kotlin/pl/hejtownik/android/ui/media/$name").readText())
            assertTrue("DisposableEffect(videoUrl, attempt, routeEpoch)" in code, "$name must release its player when the route epoch changes")
        }
    }

    @Test
    fun theTunnelBackendHasOneSocketToAnAddressLiteralAndOpensItOnlyWhileTheTunnelIsUp() {
        val code = stripKotlinComments(File(repoRoot, "android/app/src/github/kotlin/pl/hejtownik/android/route/wg/GoTunnelBackend.kt").readText())
        assertEquals(1, Regex("""\bDatagramSocket\(""").findAll(code).count(), "exactly one socket")
        assertEquals(1, Regex("""InetAddress\.getByName\(""").findAll(code).count(), "exactly one conversion, and it is of an address literal")
        val poke = code.substring(code.indexOf("override suspend fun poke("), code.indexOf("override suspend fun stats("))
        assertTrue(poke.indexOf("if (!isUp.value) return") in 0 until poke.indexOf("DatagramSocket("), "the up-check comes before the socket")
        assertTrue("config.pokeServer()" in poke, "the target is a DNS server of the validated configuration (an address, never a name)")
        val pick = stripKotlinComments(File(repoRoot, "android/app/src/main/kotlin/pl/hejtownik/android/route/wg/WgConfig.kt").readText()).substringAfter("fun pokeServer()").substringBefore("override fun toString")
        assertTrue("dnsServers.firstOrNull" in pick && "searchDomains" !in pick, "pokeServer picks among the DNS server addresses only, never a search domain")
        assertTrue(Regex("""Socket\(|URL\(|OkHttp|HttpURLConnection|openConnection""").findAll(code.replace("DatagramSocket(", "")).none(), "nothing else that opens a connection")
    }

    @Test
    fun theOnlyPlaceAnExoPlayerIsBuiltIsTheRoutedFactory() {
        val builders = sources().filter { "ExoPlayer.Builder" in stripKotlinComments(it.readText()) }.map { it.relative() }
        assertEquals(listOf("android/app/src/main/kotlin/pl/hejtownik/android/route/RoutedPlayers.kt"), builders)
    }
}
