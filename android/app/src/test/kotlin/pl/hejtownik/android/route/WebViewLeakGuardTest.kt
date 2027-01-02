package pl.hejtownik.android.route

import pl.hejtownik.android.stripKotlinComments
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WebViewLeakGuardTest {

    private val appDir = File(checkNotNull(System.getProperty("user.dir"))).also {
        check(File(it, "build.gradle.kts").exists()) { "expected working dir android/app, got $it" }
    }
    private val repoRoot = checkNotNull(appDir.parentFile?.parentFile)
    private val flavors = listOf("main", "github", "play", "debug", "release")

    private fun sources(vararg roots: String): List<File> = roots.flatMap { root ->
        File(root).walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
    }

    private val appSources: List<File> = flavors.flatMap { sources(File(appDir, "src/$it").path) }
    private fun File.code() = stripKotlinComments(readText())
    private fun File.rel() = relativeTo(repoRoot).invariantSeparatorsPath
    private fun app(path: String) = File(appDir, "src/$path").also { check(it.isFile) { "missing $path" } }.code()



    @Test
    fun theProxyControllerIsUsedInOneGithubFileAndTheShapeOfTheRuleIsThePinnedOne() {
        val using = appSources.filter { Regex("""\bProxyController\b|\bProxyConfig\b|\bsetProxyOverride\b|\bclearProxyOverride\b""").containsMatchIn(it.code()) }
        assertEquals(listOf("android/app/src/github/kotlin/pl/hejtownik/android/route/PlatformWebViewProxy.kt"), using.map { it.rel() }, "one file, github flavor only: the play build has no such dependency")
        val code = using.single().code()
        assertEquals(1, Regex("""\.addProxyRule\(""").findAll(code).count(), "exactly ONE rule")
        assertTrue("addProxyRule(rule.url)" in code, "the rule is the one the gate decided on")
        assertTrue("removeImplicitRules()" in code, "the implicit loopback bypass is removed: without it 127.0.0.1 loads directly")
        assertTrue("WebViewFeature.PROXY_OVERRIDE" in code, "the feature is checked before anything is used")
        for (forbidden in listOf("addDirect", "addBypassRule", "setReverseBypassEnabled", "socks://", "socks4", "socks5h", "DIRECT")) {
            assertFalse(forbidden in code, "$forbidden: a direct fallback, a bypass or a scheme that resolves locally")
        }
        assertTrue(Regex("""clearProxyOverride\(""").findAll(code).count() == 1, "the one place the override is taken away is the Off transition")
    }

    @Test
    fun theRuleStringsAreBuiltInOnePlaceFromALoopbackLiteral() {
        val rules = app("main/kotlin/pl/hejtownik/android/route/WebViewGate.kt") + app("main/kotlin/pl/hejtownik/android/route/WebViewProxy.kt")
        assertTrue("socks5://" in rules && "http://" in rules)
        assertTrue("RouteProxy.Loopback" in rules, "the host is the loopback literal of the seam, never a name")
        for (file in appSources) {
            if (file.rel().endsWith("route/WebViewProxy.kt")) continue
            assertFalse(Regex("""socks5?://|socks4://""").containsMatchIn(file.code()), "${file.rel()}: rule strings are built in WebViewProxy.kt only")
        }
    }

    @Test
    fun everyWebViewIsMadeBehindTheGateAndTheDriverAndThePlayerAreTheOnlyMakers() {
        val makers = appSources.filter { Regex("""(?<![A-Za-z0-9_])WebView\(""").containsMatchIn(it.code()) }.map { it.name }.sorted()
        assertEquals(listOf("AndroidWebLoginDriver.kt", "EmbedPlayer.kt"), makers, "a new WebView needs the gate, this list and the review")
        val embed = app("main/kotlin/pl/hejtownik/android/ui/media/EmbedPlayer.kt")
        assertTrue(embed.indexOf("LocalWebViewAccess.current") in 0 until embed.indexOf("WebView(context)"), "the player reads the gate's answer before it makes a WebView")
        assertTrue("as? WebViewAccess.Allowed" in embed && "key(allowed.epoch)" in embed, "only Allowed makes one, and a new epoch builds it again")
        val login = app("main/kotlin/pl/hejtownik/android/login/AndroidWebLoginDriver.kt")
        assertTrue(login.indexOf("gate.awaitDecision()") in 0 until login.indexOf("WebView(appContext)"), "the login WebView waits for the gate's decision first")
        assertTrue("!gate.permits(allowed)" in login, "a running login WebView is taken down when the gate leaves its epoch")
        assertFalse("routeInUse" in login, "the temporary 'refused whenever a route is on' switch is replaced by the gate")
    }



    @Test
    fun noWebViewIsMadeInTorModeWhileTheHoldIsOn() {
        val guard = app("main/kotlin/pl/hejtownik/android/route/RouteWebViewGuard.kt")
        assertTrue("const val TOR_WEBVIEWS_ENABLED: Boolean = false" in guard, "the hold is on; flipping it belongs to the device test of the task and to this assertion")
        val torBranch = guard.substringAfter("private suspend fun allowThroughTor")
        val hold = torBranch.indexOf("if (!torWebViewsEnabled)")
        assertTrue(hold in 0 until torBranch.indexOf("WebViewRefusal.RouteNotReady") && hold in 0 until torBranch.indexOf("proxy.supported"), "the hold is the first thing the Tor branch decides, before any state or override")
        assertTrue("TorWebViewsHeld" in torBranch.substring(hold, torBranch.indexOf("return", hold)), "and it refuses with the typed reason")
        assertTrue("RouteMode.Tor -> torWebViewsEnabled && route.state.value == RouteState.Ready" in guard, "permits() agrees")
        assertFalse("torWebViewsEnabled" in app("main/kotlin/pl/hejtownik/android/di/AppModule.kt"), "the app never overrides the constant")

        val embed = app("main/kotlin/pl/hejtownik/android/ui/media/EmbedPlayer.kt")
        val asked = embed.indexOf("check(gate.permits(allowed))")
        assertTrue(embed.indexOf("WebView(context)") in 0 until asked && asked < embed.indexOf("loadUrl(spec.embedUrl"), "the player asks the gate right before it loads the provider's page")
        val login = app("main/kotlin/pl/hejtownik/android/login/AndroidWebLoginDriver.kt")
        val permitted = login.indexOf("if (!gate.permits(allowed)) return@withContext WebSignInOutcome.FormNotFound")
        assertTrue(permitted in 0 until login.indexOf("WebView(appContext)"), "the login driver asks again right before it makes a WebView")
        assertTrue(Regex("""!gate\.permits\(allowed\)""").findAll(login).count() >= 3, "and before each step of a running one")
        assertFalse(Regex("""\.access\.value\s*(!=|==)""").containsMatchIn(login), "no host compares the stale published value on its own")
        for (file in appSources) {
            val code = file.code()
            assertFalse(Regex("""\baddDocumentStartJavaScript\b|\bWebRtcShield""").containsMatchIn(code), "${file.rel()}: the script shield was dropped in favour of the hold; do not half-ship one")
        }
    }


    @Test
    fun theLoginDriverAsksTheGateDirectlyAboveTheSubmitAndEmbedsAreTornDownByACollector() {
        val login = app("main/kotlin/pl/hejtownik/android/login/AndroidWebLoginDriver.kt")
        assertTrue(
            Regex("""if \(!gate\.permits\(allowed\)\) return stopForTheRoute\(\)\s*\n\s*if \(evaluate\(view, WebLoginScripts\.fillAndSubmit\(""").containsMatchIn(login),
            "the permits check is the statement directly above the submit: nothing that suspends sits between them",
        )
        val embed = app("main/kotlin/pl/hejtownik/android/ui/media/EmbedPlayer.kt")
        assertTrue("gate.watch(allowed, lifecycleScope)" in embed && "LocalLifecycleOwner.current.lifecycleScope" in embed, "an embed WebView is watched on the activity's lifecycleScope")
        assertTrue("watchers[0]?.cancel()" in embed && "if (tag === DiscardedTag) return" in embed, "released once, whoever gets there first")
        assertFalse("collectAsStateWithLifecycle" in app("main/kotlin/pl/hejtownik/android/ui/route/RouteLocals.kt"), "the answer is not collected lifecycle-aware")
    }


    @Test
    fun noWebViewIsMadeInExternalProxyModeAndNothingCanLiftTheHold() {
        val guard = app("main/kotlin/pl/hejtownik/android/route/RouteWebViewGuard.kt")
        assertTrue("RouteMode.Proxy -> false" in guard, "permits() says no for the proxy in every state")
        assertTrue("RouteMode.Proxy -> published.value = WebViewAccess.Refused(WebViewRefusal.ProxyWebViewsHeld)" in guard, "the answer is the typed hold")
        assertFalse(Regex("""proxyWebViewsEnabled|PROXY_WEBVIEWS""", RegexOption.IGNORE_CASE).containsMatchIn(guard + app("main/kotlin/pl/hejtownik/android/di/AppModule.kt")), "no constant, parameter or setting lifts the proxy hold")
        val embed = app("main/kotlin/pl/hejtownik/android/ui/media/EmbedPlayer.kt")
        assertTrue("WebViewRefusal.ProxyWebViewsHeld" in embed, "the player card has a line for it")
    }

    @Test
    fun theLoginScreenSaysWhyTheBrowserLoginIsOffWhileTorIsOn() {
        val screen = app("main/kotlin/pl/hejtownik/android/ui/LoginScreen.kt")
        assertTrue("loginWebHeldNoteRes(error, LocalRouteMode.current)" in screen, "the login message adds the Tor line")
    }

    @Test
    fun theGateIsTheOnlyThingThatDecidesAndWireGuardStaysRefusedUntilDevice145() {
        val guard = app("main/kotlin/pl/hejtownik/android/route/RouteWebViewGuard.kt")
        assertTrue("WebViewRefusal.WireGuardNotVerified" in guard, "WireGuard keeps its refusal until it is tested on a device")
        val torBranch = guard.substringAfter("private suspend fun allowThroughTor")
        assertTrue(torBranch.indexOf("RouteState.Ready") in 0 until torBranch.indexOf("proxy.override"), "an override is only ever set while Ready")
        assertFalse("proxy.override(" in guard.substringBefore("private suspend fun allowThroughTor"), "no override outside the Tor branch")
        val module = app("main/kotlin/pl/hejtownik/android/di/AppModule.kt")
        assertTrue("single<WebViewGate>" in module && "RouteWebViewGuard(" in module, "the app binds the guard as THE gate")
        assertTrue("gate = LazyWebViewGate(lazy { get<WebViewGate>() })" in module, "and the login driver gets it, looked up on first use (building the session graph must not start the guard)")
    }

    @Test
    fun theRootProvidesTheGateAndTheEmbedHostsAreBuiltOnIt() {
        val banner = app("main/kotlin/pl/hejtownik/android/ui/route/RouteBanner.kt")
        assertTrue("WebViewAccessHost(" in banner && "LocalRouteMode provides" in banner, "the root frame tells everything below what the gate says")
        assertTrue("RouteLeaveHost(" in banner, "and carries the leave question")
    }



    @Test
    fun everyStartOfAnotherAppIsOnTheListAndTheShareAndLinkOnesAreGated() {
        val shareReader = appSources.single { it.path.replace('\\', '/').endsWith("/src/main/kotlin/pl/hejtownik/android/share/SharedTextIntent.kt") }
        assertFalse(Regex("""\bstartActivity\(|\bopenUri\(|\bcreateChooser\(|ACTION_VIEW|\bIntent\(""").containsMatchIn(shareReader.code()), "the share reader only receives: it starts nothing (MessagingSurfaceGuardTest pins what it reads)")
        val starters = appSources.filter { it != shareReader && Regex("""\bstartActivity\(|\bopenUri\(|\bcreateChooser\(|ACTION_VIEW|ACTION_SEND""").containsMatchIn(it.code()) }.map { it.name }.sorted()


        assertEquals(listOf("ExternalLeave.kt", "OpenSavedMedia.kt", "PendingIntents.kt", "SystemSettingsLinks.kt"), starters, "a new way to start another app must be gated and listed here")
        val design = File(repoRoot, "android/designsystem/src/main/kotlin/pl/hejtownik/designsystem/markdown/ExternalUrl.kt").code()
        assertTrue("fun UriHandler.openExternalUrl(" in design && "fun Context.shareText(" in design, "the two designsystem entry points the gate wraps")
    }

    @Test
    fun everyShareCallSiteAsksTheGateFirst() {
        val callers = appSources.filter { Regex("""\.shareText\(""").containsMatchIn(it.code()) }
        assertEquals(listOf("PostDetailScreen.kt", "PostListSection.kt", "SummonSheet.kt", "WatchEditorScreen.kt"), callers.map { it.name }.sorted())
        for (file in callers) {
            val code = file.code()
            assertTrue("LocalExternalLeave.current" in code, "${file.name} must read the leave gate")
            for (call in Regex("""\.shareText\(""").findAll(code)) {
                val before = code.substring(0, call.range.first).takeLast(160)
                assertTrue("leave.request(LeaveKind.Share)" in before, "${file.name}: shareText runs inside leave.request(LeaveKind.Share)")
            }
        }
    }

    @Test
    fun everyActivityThatShowsLinksHasTheLeaveHost() {
        val conversation = app("main/kotlin/pl/hejtownik/android/ConversationActivity.kt")
        assertTrue("RouteLeaveHost(" in conversation && "WebViewAccessHost(" in conversation, "the conversation screen (notification, bubble) is its own root: it opens links, and the gate is provided to it too")
        val handler = app("main/kotlin/pl/hejtownik/android/ui/route/ExternalLeave.kt")
        assertTrue("LocalUriHandler provides handler" in handler && "LeavingUriHandler(delegate, gate)" in handler, "every openUri below the host goes through the gate")
        assertTrue("mustAsk = { policy.mode == RouteMode.Tor || policy.mode == RouteMode.Proxy }" in handler, "Tor and the external proxy: WireGuard behaves as before (spec 8.2 will tell whether a dialog is wanted there)")
        assertTrue("modeNow = { policy.mode }" in handler, "the dialog names the route the link leaves")
    }

    @Test
    fun everyComposeRootIsEitherTheMainShellOrCarriesBothHosts() {
        val roots = appSources.filter { Regex("""\bsetContent\s*[({]""").containsMatchIn(it.code()) }.map { it.name }.sorted()

        assertEquals(listOf("ConversationActivity.kt", "MainActivity.kt", "ProfileFixtureActivity.kt"), roots, "a new Compose root must carry the gate and the leave host, then be listed here")
        assertTrue("RootScreen()" in app("main/kotlin/pl/hejtownik/android/MainActivity.kt"), "the main activity shows the shell")
        val root = app("main/kotlin/pl/hejtownik/android/ui/RootScreen.kt")
        assertTrue("RouteBannerHost {" in root, "which sits inside the banner host (gate, mode, leave host)")
    }



    @Test
    fun theRunnersAreHandedTheRouteAndAskItBeforeAnyRequest() {
        val module = app("main/kotlin/pl/hejtownik/android/di/AppModule.kt")
        for (runner in listOf("MessagePollRunner(", "QuestReminderRunner(")) {
            val body = module.substring(module.indexOf(runner)).substringBefore("\n    }\n")
            assertTrue("route = get()" in body, "$runner gets the route")
        }
        val polls = app("main/kotlin/pl/hejtownik/android/messages/MessagePollRunner.kt")
        assertTrue(polls.indexOf("route.check()") in 0 until polls.indexOf("users.me()"), "the poller asks the route before GET /account")
        val quests = app("main/kotlin/pl/hejtownik/android/quests/reminder/QuestReminderRunner.kt")
        assertTrue(quests.indexOf("route.check()") in 0 until quests.indexOf("requestsToday = state.requestsToday + 1"), "the reminder asks the route before it spends a read of the day")
        for (worker in listOf("messages/MessagePollWorker.kt", "quests/reminder/QuestReminderWorker.kt")) {
            assertFalse(Regex("""\bTor|startForeground|startService|setForeground""").containsMatchIn(app("main/kotlin/pl/hejtownik/android/$worker")), "$worker never starts or names Tor")
        }
    }
}
