package pl.hejtownik.android

import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MessagingSurfaceGuardTest {

    private val appDir = File(checkNotNull(System.getProperty("user.dir"))).also {
        check(File(it, "build.gradle.kts").exists()) { "expected working dir android/app, got $it" }
    }

    private fun kotlinSources(dir: File): List<File> = dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

    private fun withoutComments(source: String): String = stripKotlinComments(source)

    private val allSources: List<File>
        get() = listOf("main", "debug", "release", "github", "play").flatMap { kotlinSources(File(appDir, "src/$it")) }



    private class Component(val kind: String, val name: String, val exported: Boolean, val permission: String?, val foregroundServiceType: String? = null, val process: String? = null)

    private class Merged(val variant: String, val permissions: Set<String>, val maxSdk: Map<String, String>, val components: List<Component>, val application: Map<String, String>, val topLevel: Set<String>)

    private fun mergedManifest(variant: String): Merged {
        val path = System.getProperty("merged.manifest.$variant")
        assertTrue(!path.isNullOrBlank(), "the system property merged.manifest.$variant is not set: build.gradle.kts must hand the merged manifest to the unit tests")
        val file = File(path)
        assertTrue(file.isFile, "the merged $variant manifest does not exist at $path: the test task must depend on the manifest merge")
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        val root = factory.newDocumentBuilder().parse(file).documentElement
        val android = "http://schemas.android.com/apk/res/android"
        val permissions = mutableSetOf<String>()
        val maxSdk = mutableMapOf<String, String>()
        val components = mutableListOf<Component>()
        fun children(parent: Element): List<Element> =
            (0 until parent.childNodes.length).map { parent.childNodes.item(it) }.filter { it.nodeType == Node.ELEMENT_NODE }.map { it as Element }
        for (element in children(root)) {
            if (element.tagName == "uses-permission" || element.tagName == "uses-permission-sdk-23") {
                permissions += element.getAttributeNS(android, "name")
                element.getAttributeNS(android, "maxSdkVersion").takeIf { it.isNotEmpty() }?.let { maxSdk[element.getAttributeNS(android, "name")] = it }
            }
            if (element.tagName == "application") {
                for (component in children(element)) {
                    if (component.tagName !in setOf("activity", "activity-alias", "service", "receiver", "provider")) continue
                    val explicit = component.getAttributeNS(android, "exported")

                    val exported = if (explicit.isNotEmpty()) explicit == "true" else children(component).any { it.tagName == "intent-filter" }
                    components += Component(
                        kind = component.tagName,
                        name = component.getAttributeNS(android, "name"),
                        exported = exported,
                        permission = component.getAttributeNS(android, "permission").takeIf { it.isNotEmpty() },
                        foregroundServiceType = component.getAttributeNS(android, "foregroundServiceType").takeIf { it.isNotEmpty() },
                        process = component.getAttributeNS(android, "process").takeIf { it.isNotEmpty() },
                    )
                }
            }
        }
        val application = children(root).firstOrNull { it.tagName == "application" }?.let { app ->
            (0 until app.attributes.length).associate { app.attributes.item(it).let { a -> a.nodeName to a.nodeValue } }
        }.orEmpty()
        return Merged(variant, permissions, maxSdk, components, application, children(root).map { it.tagName }.toSet())
    }

    private val flavors = listOf("github", "play")
    private val variants = flavors.flatMap { listOf("${it}Debug", "${it}Release") }
    private fun isDebug(variant: String) = variant.endsWith("Debug")
    private fun flavorOf(variant: String) = variant.removeSuffix("Debug").removeSuffix("Release")

    @Test
    fun exactlyTheMergedManifestsOfTheFourVariantsAreHandedOverAndNothingElse() {

        val handedOver = System.getProperties().stringPropertyNames().filter { it.startsWith("merged.manifest.") }.map { it.removePrefix("merged.manifest.") }.sorted()
        assertEquals(variants.sorted(), handedOver, "the variants whose merged manifest Gradle hands to the tests")
    }

    @Test
    fun theMergedReleaseManifestIsNotDebuggableDoesNotAllowBackupOrCleartextAndAddsNoQueriesOrFeatures() {
        for (variant in variants.filterNot(::isDebug)) {
            val release = mergedManifest(variant)
            assertTrue(release.application["android:debuggable"] != "true", "$variant must not be debuggable")
            assertEquals("false", release.application["android:allowBackup"], "$variant: the merge keeps allowBackup=false")
            assertEquals("false", release.application["android:usesCleartextTraffic"], "$variant: the merge keeps cleartext traffic off")
            for (name in listOf("queries", "uses-feature")) {
                assertFalse(name in release.topLevel, "a library must not add <$name> to the $variant manifest (package visibility and the Play device filter are decisions)")
            }
        }
    }

    @Test
    fun theMergedManifestsOfEveryVariantAreReadAndNeverSkipped() {
        for (variant in variants) {
            val merged = mergedManifest(variant)
            assertTrue("android.permission.INTERNET" in merged.permissions, "the $variant manifest was read but has no INTERNET: is it the right file?")
            assertTrue(merged.components.any { it.name == "pl.hejtownik.android.MainActivity" }, "the $variant manifest has no MainActivity: is it the right file?")
        }
    }

    @Test
    fun theMergedManifestsExportExactlyTheAllowListedComponents() {



        val allowed = mapOf(
            "pl.hejtownik.android.MainActivity" to null,
            "androidx.work.impl.background.systemjob.SystemJobService" to "android.permission.BIND_JOB_SERVICE",
            "androidx.profileinstaller.ProfileInstallReceiver" to "android.permission.DUMP",
            "androidx.work.impl.diagnostics.DiagnosticsReceiver" to "android.permission.DUMP",
        )

        val debugOnlyExported = mapOf("androidx.compose.ui.tooling.PreviewActivity" to null)
        for (variant in variants) {
            val exported = mergedManifest(variant).components.filter { it.exported }
            val allowedHere = if (isDebug(variant)) allowed + debugOnlyExported else allowed
            for (component in exported) {
                assertTrue(component.name in allowedHere, "$variant: ${component.name} is exported and not on the allow-list (${allowedHere.keys})")
                assertEquals(allowedHere.getValue(component.name), component.permission, "$variant: ${component.name} must be exported behind ${allowedHere[component.name]}")
            }
            assertTrue(exported.any { it.name == "pl.hejtownik.android.MainActivity" }, "$variant: MainActivity is the launcher and must stay exported")
        }
    }

    @Test
    fun everyComponentOfTheAppItselfIsKnownAndTheDebugOnesNeverReachRelease() {

        val own = setOf(
            "pl.hejtownik.android.MainActivity", "pl.hejtownik.android.ConversationActivity", "pl.hejtownik.android.NotificationTargetActivity",
            "pl.hejtownik.android.messages.MessageReplyReceiver", "pl.hejtownik.android.messages.MessageMarkReadReceiver",
            "pl.hejtownik.android.quests.widget.QuestWidgetProvider",
        )


        val githubOnly = setOf("pl.hejtownik.tor.TorHostService", "pl.hejtownik.tor.TorRunnerService", "pl.hejtownik.android.route.tor.TorStopReceiver", "pl.hejtownik.android.automation.QuestAutomationStopReceiver")

        val debugOnly = setOf("pl.hejtownik.android.ui.profile.ProfileFixtureActivity")
        for (flavor in flavors) {
            val release = mergedManifest("${flavor}Release").components.map { it.name }.filter { it.startsWith("pl.hejtownik.") }.toSet()
            val ownHere = if (flavor == "github") own + githubOnly else own
            assertEquals(ownHere, release, "${flavor}Release: the app's own components (no debug-only one)")
            val debug = mergedManifest("${flavor}Debug").components.map { it.name }.filter { it.startsWith("pl.hejtownik.") }.toSet()
            assertEquals(ownHere + debugOnly, debug, "${flavor}Debug: the app's own components plus the debug-only ones")
        }
        val mainManifest = File(appDir, "src/main/AndroidManifest.xml").readText()
        val debugManifest = File(appDir, "src/debug/AndroidManifest.xml")
        assertTrue(debugManifest.isFile, "src/debug/AndroidManifest.xml declares the debug-only components")
        val debugText = debugManifest.readText()
        val declared = Regex("""<(activity|service|receiver|provider)\b[^>]*>""").findAll(debugText).map { it.value }.toList()
        assertEquals(debugOnly.size, declared.size, "src/debug/AndroidManifest.xml declares exactly the debug-only components")
        for (name in debugOnly) {
            val relative = name.removePrefix("pl.hejtownik.android")
            val element = declared.singleOrNull { """android:name="$relative"""" in it || """android:name="$name"""" in it }
            assertTrue(element != null, "$name is declared in src/debug/AndroidManifest.xml")
            assertTrue("""android:exported="false"""" in element, "$name is declared with android:exported=\"false\"")
            assertFalse(name.substringAfterLast('.') in mainManifest, "$name is debug-only: it is absent from src/main/AndroidManifest.xml")
            for (flavor in flavors) {
                assertTrue(mergedManifest("${flavor}Debug").components.single { it.name == name }.let { !it.exported }, "$name is not exported in the merged ${flavor}Debug manifest")
                assertFalse(name in mergedManifest("${flavor}Release").components.map { it.name }, "$name is absent from the ${flavor}Release merge")
            }
        }

        val exportedEverywhere = variants.flatMap { v -> mergedManifest(v).components.filter { it.exported }.map { it.name } }
        for (name in debugOnly) assertFalse(name in exportedEverywhere, "$name must never be exported")
    }

    private val commonPermissions = setOf(
        "android.permission.INTERNET",
        "android.permission.POST_NOTIFICATIONS",
        "android.permission.ACCESS_NETWORK_STATE",
        "android.permission.RECEIVE_BOOT_COMPLETED",
        "android.permission.WRITE_EXTERNAL_STORAGE",
    )

    private val githubForegroundPermissions = setOf(
        "android.permission.FOREGROUND_SERVICE",
        "android.permission.FOREGROUND_SERVICE_SPECIAL_USE",
    )

    private val reviewedPermissions: Map<String, Set<String>> = mapOf("github" to commonPermissions + githubForegroundPermissions, "play" to commonPermissions)

    private val signaturePermission = "pl.hejtownik.app.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"

    private val repoRoot: File get() = checkNotNull(checkNotNull(appDir.parentFile).parentFile)

    @Test
    fun theReleaseWorkflowsPermissionAssertionIsTheGuardsListAndTheDocsSayTheSameThing() {


        val workflow = File(repoRoot, ".github/workflows/release.yml").readText()
        val printf = Regex("""printf '%s\\n' ([^|\n]+)\| sort -u > "\$\{RUNNER_TEMP\}/allowed\.txt"""").find(workflow)
        assertTrue(printf != null, "release.yml must keep the 'printf ... | sort -u > allowed.txt' allow-list of the aapt2 assertion")
        val inWorkflow = printf.groupValues[1].trim().split(Regex("\\s+")).toSet()

        assertEquals(reviewedPermissions.getValue("github") + signaturePermission, inWorkflow, "release.yml's allow-list and the guard's reviewed list of the github flavor must be identical")
        assertTrue("grep -qxF android.permission.INTERNET" in workflow, "release.yml still insists on INTERNET")

        val short = reviewedPermissions.values.flatten().toSet().map { it.removePrefix("android.permission.") }
        for (doc in listOf("docs/release.md", "PRIVACY.md")) {
            val text = File(repoRoot, doc).readText()
            for (name in short) assertTrue(name in text, "$doc must name $name (the same list as the guard)")
            assertTrue("DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION" in text, "$doc must name androidx's signature permission")
        }
        val changelog = File(repoRoot, "CHANGELOG.md").readText()
        for (name in short - "INTERNET") assertTrue(name in changelog, "CHANGELOG.md must name the new permission $name")
        assertTrue("DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION" in changelog, "CHANGELOG.md names androidx's signature permission")

        val listing = File(repoRoot, "docs/store/listing.md").readText()
        assertFalse(Regex("""tylko internet|only the internet|internet only""", RegexOption.IGNORE_CASE).containsMatchIn(listing), "the store listing must not say the app asks for the internet only")
        assertTrue(Regex("""Uprawnienia:[^\n]*powiadomie[^\n]*po restarcie""").containsMatchIn(listing), "the Polish listing names the notification permission and the restart")
        assertTrue(Regex("""Permissions:[^\n]*notifications[^\n]*reboot""").containsMatchIn(listing), "the English listing names the notification permission and the reboot")
    }

    @Test
    fun theStoragePermissionIsMergedWithMaxSdk28InEveryVariant() {
        for (variant in variants) {
            assertEquals("28", mergedManifest(variant).maxSdk["android.permission.WRITE_EXTERNAL_STORAGE"], "$variant: WRITE_EXTERNAL_STORAGE is declared up to API 28 only")
        }
        val workflow = File(repoRoot, ".github/workflows/release.yml").readText()
        assertTrue("WRITE_EXTERNAL_STORAGE' maxSdkVersion='28'" in workflow, "release.yml checks the APK's maxSdkVersion of the storage permission")
    }

    @Test
    fun theMergedManifestsAskForExactlyTheReviewedPermissions() {



        for (variant in variants) {
            val reviewed = reviewedPermissions.getValue(flavorOf(variant))
            val permissions = mergedManifest(variant).permissions.filterNot { it.endsWith(".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION") }.toSet()
            assertEquals(reviewed, permissions, "$variant: the merged permissions changed; a new one needs a review (docs/development.md)")
            for (forbidden in permissions) {
                assertFalse(forbidden == "android.permission.SYSTEM_ALERT_WINDOW", "$variant: no overlay permission, ever (bubbles are the platform's own)")

                assertFalse(flavorOf(variant) == "play" && forbidden.startsWith("android.permission.FOREGROUND_SERVICE"), "$variant: no foreground service of any type ($forbidden)")
                assertFalse(flavorOf(variant) == "play" && forbidden.contains("VPN"), "$variant: no VPN permission in the play flavor ($forbidden)")
                assertFalse(forbidden.contains("EXACT_ALARM"), "$variant: no exact alarms ($forbidden)")
                assertFalse(forbidden == "android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS", "$variant: no battery-optimisation exemption")
            }
        }
    }

    @Test
    fun theWakeLockIsRemovedFromTheMergedManifest() {



        for (variant in variants) {
            assertFalse("android.permission.WAKE_LOCK" in mergedManifest(variant).permissions, "$variant: WAKE_LOCK must stay removed from the merge")
        }
    }

    @Test
    fun theForegroundServiceOfWorkManagerIsRemovedFromTheMergedManifest() {
        for (variant in variants) {
            val services = mergedManifest(variant).components.map { it.name }
            assertFalse("androidx.work.impl.foreground.SystemForegroundService" in services, "$variant: WorkManager's foreground service must be removed (spec 16.10)")
        }
        val source = File(appDir, "src/main/AndroidManifest.xml").readText()
        assertTrue(Regex("""<service[^>]*SystemForegroundService[^>]*tools:node="remove"""", RegexOption.DOT_MATCHES_ALL).containsMatchIn(source), "the source manifest removes SystemForegroundService with tools:node=\"remove\"")


        val declaration = Regex("""<uses-permission\b[^>]*FOREGROUND_SERVICE[^>]*>""")
        assertTrue(declaration.findAll(source).none(), "src/main/AndroidManifest.xml must not mention FOREGROUND_SERVICE*: the removal is in the flavor manifests")
        val play = File(appDir, "src/play/AndroidManifest.xml").readText()
        val playDeclarations = declaration.findAll(play).map { it.value }.toList()
        assertTrue(playDeclarations.isNotEmpty(), "src/play/AndroidManifest.xml removes WorkManager's FOREGROUND_SERVICE")
        assertTrue(playDeclarations.all { """tools:node="remove"""" in it }, "FOREGROUND_SERVICE* permissions are only ever removed in the play flavor")
        assertFalse("<service" in play, "the play flavor declares no service of its own")
    }

    @Test
    fun onlyTheGithubFlavorHasAForegroundServiceAndItIsTheNotExportedSpecialUseTorHostInItsOwnProcess() {


        val github = File(appDir, "src/github/AndroidManifest.xml").readText()
        for (permission in listOf("FOREGROUND_SERVICE", "FOREGROUND_SERVICE_SPECIAL_USE")) {
            assertTrue(Regex("""<uses-permission\s+android:name="android.permission.$permission"\s*/>""").containsMatchIn(github), "src/github/AndroidManifest.xml asks for $permission")
        }
        assertFalse("tools:node=\"remove\"" in github, "the github flavor no longer removes the foreground service permission")
        for (variant in variants) {
            val withType = mergedManifest(variant).components.filter { it.foregroundServiceType != null }
            if (flavorOf(variant) == "github") {
                assertEquals(listOf("pl.hejtownik.tor.TorHostService"), withType.map { it.name }, "$variant: exactly the Tor host is a foreground service")
                val host = withType.single()
                assertEquals("specialUse", host.foregroundServiceType, "$variant: the type is specialUse")
                assertFalse(host.exported, "$variant: the Tor host is not exported")
                assertEquals(":tor", host.process, "$variant: the Tor host runs in the :tor process")
                val raw = File(checkNotNull(System.getProperty("merged.manifest.$variant"))).readText()
                assertTrue(Regex("""PROPERTY_SPECIAL_USE_FGS_SUBTYPE"\s+android:value="[^"]+"""").containsMatchIn(raw), "$variant: the specialUse subtype property is declared with a value")
                val runner = mergedManifest(variant).components.single { it.name == "pl.hejtownik.tor.TorRunnerService" }
                assertFalse(runner.exported, "$variant: the runner is not exported")
                assertEquals(":tor", runner.process, "$variant: the runner runs in the :tor process")
                assertEquals(null, runner.foregroundServiceType, "$variant: the runner is no foreground service of its own")
                val receiver = mergedManifest(variant).components.single { it.name == "pl.hejtownik.android.route.tor.TorStopReceiver" }
                assertFalse(receiver.exported, "$variant: the stop receiver is not exported")
                assertEquals(null, receiver.process, "$variant: the stop receiver runs in the main process")
            } else {
                assertEquals(emptyList(), withType.map { it.name }, "$variant: no foreground service in the play flavor")
                assertFalse(mergedManifest(variant).components.any { it.name.startsWith("pl.hejtownik.tor.") || it.process != null }, "$variant: no Tor component and no second process in the play flavor")
            }
        }
    }

    @Test
    fun onlyTheGithubFlavorHasAVpnServiceAndItIsTheLibrarysOwnNotExportedBehindTheSystemPermission() {


        val vpnService = "com.wireguard.android.backend.GoBackend\$VpnService"
        for (variant in variants) {
            val merged = mergedManifest(variant)
            val services = merged.components.filter { it.kind == "service" }
            val vpn = services.filter { it.name.contains("VpnService") }
            if (flavorOf(variant) == "github") {
                assertEquals(listOf(vpnService), vpn.map { it.name }, "$variant: exactly the tunnel library's VpnService")
                assertFalse(vpn.single().exported, "$variant: the VpnService is not exported")
                assertEquals("android.permission.BIND_VPN_SERVICE", vpn.single().permission, "$variant: only the system may bind the VpnService")
            } else {
                assertEquals(emptyList(), vpn.map { it.name }, "$variant: the play flavor has no VpnService")
                val raw = File(checkNotNull(System.getProperty("merged.manifest.$variant"))).readText()
                assertFalse(raw.contains("wireguard", ignoreCase = true) || raw.contains("android.net.VpnService"), "$variant: nothing of WireGuard or a VPN service in the merged manifest")
            }

            assertFalse(merged.permissions.any { it.contains("VPN", ignoreCase = true) }, "$variant: no VPN permission (the consent is the system dialog of VpnService.prepare)")
        }
    }



    private val shareReaderPath = "/src/main/kotlin/pl/hejtownik/android/share/SharedTextIntent.kt"

    private val surfaceRules = Regex(
        """\bcreateChooser\b|\bShareCompat\b|\bstartChooser\b|\bparseUri\b|\bACTION_SEND\b|\bACTION_SEND_MULTIPLE\b|android\.intent\.action\.SEND|\bACTION_SENDTO\b|\bACTION_DIAL\b|\bACTION_CALL\b|\bnewWakeLock\b|\bsetWakeMode\b|\bsetForeground\b|\bForegroundInfo\b|\bstartForegroundService\b|\bstartForeground\b|\bsetExpedited\b|\bOutOfQuotaPolicy\b|SCHEDULE_EXACT_ALARM|USE_EXACT_ALARM|\bsetExact\w*\(|\bsetAlarmClock\b|\bAlarmManager\b|SYSTEM_ALERT_WINDOW|TYPE_APPLICATION_OVERLAY|REQUEST_IGNORE_BATTERY_OPTIMIZATIONS""",
    )

    private fun surfaceViolation(path: String, name: String, code: String): String? {
        var scanned = code
        if (name == "TorKeeper.kt" && "/src/github/" in path && "/route/tor/" in path) {
            val serviceStarters = Regex("""\bstartForegroundService\b""")
            if (serviceStarters.findAll(scanned).count() != 1) return "TorKeeper.kt starts the Tor service in exactly one place"
            scanned = serviceStarters.replace(scanned, "")
        }
        if (path.endsWith(shareReaderPath)) {
            val send = Regex("""\bACTION_SEND\b""")
            if (send.findAll(scanned).count() != 1) return "the share reader names ACTION_SEND exactly once"
            scanned = send.replace(scanned, "")
        }
        return surfaceRules.find(scanned)?.value
    }

    @Test
    fun noSourceFileKeepsAWakeLockStartsAForegroundServiceExpeditesWorkOrSetsAnExactAlarm() {
        assertTrue(allSources.size > 100, "the scan must reach the whole app")
        for (file in allSources) {
            val hit = surfaceViolation(file.invariantSeparatorsPath, file.name, withoutComments(file.readText()))
            assertTrue(hit == null, "${file.path}: $hit is never used (spec 11 T8, 16.10)")
        }
    }

    @Test
    fun theSurfaceScanStillCatchesAChooserAShareCompatAndASecondSendFile() {
        val elsewhere = "/src/main/kotlin/pl/hejtownik/android/other/Other.kt"
        assertEquals("createChooser", surfaceViolation(elsewhere, "Other.kt", "Intent.createChooser(a, b)"))
        assertEquals("ShareCompat", surfaceViolation(elsewhere, "Other.kt", "ShareCompat.IntentBuilder(a)"))
        assertEquals("ACTION_SEND", surfaceViolation(elsewhere, "Other.kt", "val a = Intent.ACTION_SEND"))
        assertEquals("ACTION_SEND_MULTIPLE", surfaceViolation(elsewhere, "Other.kt", "val a = Intent.ACTION_SEND_MULTIPLE"))
        assertEquals("ACTION_SEND", surfaceViolation("/src/main/kotlin/pl/hejtownik/android/share/Copy.kt", "Copy.kt", "val a = Intent.ACTION_SEND"), "a copy of the reader under another name or folder is a second file")
        assertEquals("ACTION_SEND", surfaceViolation("/src/github/kotlin/pl/hejtownik/android/share/SharedTextIntent.kt", "SharedTextIntent.kt", "val a = Intent.ACTION_SEND"), "only the file of the main source set is the reader")
        assertEquals("the share reader names ACTION_SEND exactly once", surfaceViolation("/x$shareReaderPath", "SharedTextIntent.kt", "a == Intent.ACTION_SEND || a == Intent.ACTION_SEND"))
        assertEquals("the share reader names ACTION_SEND exactly once", surfaceViolation("/x$shareReaderPath", "SharedTextIntent.kt", "val a = 1"))
        assertEquals("createChooser", surfaceViolation("/x$shareReaderPath", "SharedTextIntent.kt", "a == Intent.ACTION_SEND; Intent.createChooser(a, b)"), "the reader gets no chooser either")
        assertEquals("ACTION_SEND_MULTIPLE", surfaceViolation("/x$shareReaderPath", "SharedTextIntent.kt", "a == Intent.ACTION_SEND; Intent.ACTION_SEND_MULTIPLE"))
        assertEquals("android.intent.action.SEND", surfaceViolation(elsewhere, "Other.kt", "val a = \"android.intent.action.SEND\""), "the literal is the same door as the constant")
        assertEquals("android.intent.action.SEND", surfaceViolation(elsewhere, "Other.kt", "val a = \"android.intent.action.SEND_MULTIPLE\""))
        assertEquals("android.intent.action.SEND", surfaceViolation("/x$shareReaderPath", "SharedTextIntent.kt", "a == Intent.ACTION_SEND || a == \"android.intent.action.SEND\""), "not even in the reader")
        assertEquals(null, surfaceViolation("/x$shareReaderPath", "SharedTextIntent.kt", "a == Intent.ACTION_SEND"))
    }

    @Test
    fun theOneShareReaderReadsOnlyTheTextAndTheSubjectAndIsCalledOnlyFromTheActivity() {
        val file = allSources.single { it.invariantSeparatorsPath.endsWith(shareReaderPath) }
        val code = withoutComments(file.readText())
        assertEquals(1, Regex("""\bACTION_SEND\b""").findAll(code).count(), "one ACTION_SEND")
        assertTrue("\"text/plain\"" in code && "intent.type != PLAIN_TEXT" in code, "only plain text")
        assertEquals(listOf("EXTRA_SUBJECT", "EXTRA_TEXT"), Regex("""\bEXTRA_\w+""").findAll(code).map { it.value }.toSet().sorted(), "the two text extras and no other")
        assertEquals(2, Regex("""getCharSequenceExtra\(""").findAll(code).count(), "exactly two reads")
        val never = Regex("""EXTRA_STREAM|EXTRA_INTENT|EXTRA_INITIAL_INTENTS|EXTRA_HTML_TEXT|clipData|ClipData|\bgetParcelable|\bgetSerializable|getExtras|\.extras\b|\.data\b|dataString|getData\b|\bUri\b|openInputStream|ContentResolver|\bContext\b|startActivity|\bIntent\(|createChooser|ShareCompat|\bLog\.|println|printStackTrace|Timber|Logger|"(file|https?|intent|mailto|content|javascript|tel|sms):""")
        assertTrue(never.find(code) == null, "the reader never opens a stream, a clip, an address or a log (${never.find(code)?.value})")
        val callers = allSources.filter { !it.invariantSeparatorsPath.endsWith(shareReaderPath) && "takeSharedPost(" in withoutComments(it.readText()) }.map { it.invariantSeparatorsPath.substringAfter("/src/") }
        assertEquals(listOf("main/kotlin/pl/hejtownik/android/MainActivity.kt"), callers, "the exported activity is the one caller")
        val main = mainFile("MainActivity.kt")
        assertEquals(2, Regex("""handleShare\(intent\)""").findAll(main).count(), "a fresh start and a new intent hand the intent over, nothing else")
        val root = mainFile("ui/RootScreen.kt")
        assertTrue(root.indexOf("sharedPosts.clear()") in 0 until root.indexOf("logout()"), "a logout drops what waits to be shared, before the session goes")
        assertTrue("if (savedInstanceState == null) handleShare(intent)" in main, "a rotation or a restart from saved state never reads the intent again")
    }

    @Test
    fun theNotificationAdaptersExistWhereTheGuardsLookForThem() {
        for (name in listOf("PendingIntents.kt", "SystemSettingsLinks.kt", "NotificationAdapter.kt", "NotificationChannels.kt")) {
            assertTrue(File(appDir, "src/main/kotlin/pl/hejtownik/android/messages/notify/$name").isFile, "messages/notify/$name must exist")
        }
    }

    private fun notifyFile(name: String): String = withoutComments(File(appDir, "src/main/kotlin/pl/hejtownik/android/messages/notify/$name").readText())

    @Test
    fun theOnlyIntentsAreBuiltInTheTwoNotifyFilesAndTheyHoldNoUrlAndNoImplicitIntent() {


        val twoFiles = setOf("PendingIntents.kt", "SystemSettingsLinks.kt")
        val launch = Regex("""\bIntent\(|\bstartActivity\(|\bstartActivities\(|\bTaskStackBuilder\b|\bsendBroadcast\(""")
        for (file in allSources) {
            if (file.name in twoFiles && "/messages/notify/" in file.invariantSeparatorsPath) continue

            if (file.name == "TorIntents.kt" && "/src/github/" in file.invariantSeparatorsPath && "/route/tor/" in file.invariantSeparatorsPath) continue

            if (file.name == "AutomationIntents.kt" && "/src/github/" in file.invariantSeparatorsPath && "/automation/" in file.invariantSeparatorsPath) continue

            if (file.name == "OpenSavedMedia.kt" && "/mediasave/" in file.invariantSeparatorsPath) continue
            val hit = launch.find(withoutComments(file.readText()))
            assertTrue(hit == null, "${file.path}: ${hit?.value} is only for messages/notify/{${twoFiles.joinToString()}}")
        }
        val bad = Regex("""ACTION_VIEW|ACTION_SEND|ACTION_SENDTO|createChooser|\bUri\.parse\(|"(file|https?|intent|mailto|content|javascript|tel|sms):|\bsetPackage\(null|ACTION_MAIN|CATEGORY_LAUNCHER|\.openUri\(|setPackage\(|FLAG_GRANT_PERSISTABLE|parseUri\(|Intent\.getIntent""")
        for (name in twoFiles) {
            val code = notifyFile(name)
            val hit = bad.find(code)
            assertTrue(hit == null, "$name: no URL, no viewer, no chooser, no parsed data (${hit?.value})")
            for (create in Regex("""\bIntent\(([^)]*)\)""").findAll(code)) {

                assertTrue(
                    Regex("""\w+,\s*\w+::class\.java|Settings\.ACTION_(APP_NOTIFICATION_SETTINGS|APP_NOTIFICATION_BUBBLE_SETTINGS|CHANNEL_NOTIFICATION_SETTINGS)|\bPRIVATE_ACTION\b""").containsMatchIn(create.groupValues[1]),
                    "$name: Intent(${create.groupValues[1]}) must be explicit (a class) or one of the three settings actions",
                )
            }
        }
        val pending = notifyFile("PendingIntents.kt")

        for (uri in Regex("""\bUri\.Builder\(\)|\bUri\.\w+\(""").findAll(pending)) {
            assertTrue(uri.value == "Uri.Builder()", "PendingIntents.kt builds data with Uri.Builder() only (found ${uri.value})")
        }
        assertTrue("PendingIntentSpec.SCHEME" in pending || "hejtownik-internal" in pending, "PendingIntents.kt builds the private identity URI (scheme hejtownik-internal) from the spec's parts")
    }

    @Test
    fun openSavedMediaOpensOnlyOurOwnGalleryEntries() {

        val file = allSources.single { it.name == "OpenSavedMedia.kt" && "/mediasave/" in it.invariantSeparatorsPath }
        val code = withoutComments(file.readText())
        assertTrue("isOpenableSavedMedia(uri, mime)" in code && "uri.startsWith(SAVED_MEDIA_URI_PREFIX)" in code, "the address is checked before anything is built")
        assertTrue("\"content://media/\"" in code, "the only accepted address is a MediaStore entry")
        assertEquals(1, Regex("""\bIntent\(""").findAll(code).count(), "exactly one Intent")
        assertEquals(1, Regex("""\bstartActivity\(""").findAll(code).count(), "exactly one launch")
        val bad = Regex("""ACTION_SEND|ACTION_SENDTO|createChooser|"(file|https?|intent|mailto|javascript|tel|sms):|ACTION_MAIN|CATEGORY_LAUNCHER|ACTION_OPEN_DOCUMENT|FLAG_GRANT_WRITE|\.openUri\(|setPackage\(|FLAG_GRANT_PERSISTABLE|parseUri\(|Intent\.getIntent""")
        assertTrue(bad.find(code) == null, "OpenSavedMedia.kt: read-only view of a content address, no chooser, no web scheme (${bad.find(code)?.value})")

        val callers = allSources.filter { "openSavedMedia(" in it.readText() && it.name != "OpenSavedMedia.kt" }.map { it.name }
        assertEquals(listOf("MediaSaveHandle.kt"), callers, "openSavedMedia is called from MediaSaveHandle only, with the saved address")
    }

    @Test
    fun theSystemSettingsLinksOpenOnlyTheThreeNotificationSettingsPagesOfThisApp() {
        val code = notifyFile("SystemSettingsLinks.kt")
        val actions = Regex("""Settings\.(ACTION_\w+)""").findAll(code).map { it.groupValues[1] }.toSet()
        assertEquals(setOf("ACTION_APP_NOTIFICATION_SETTINGS", "ACTION_APP_NOTIFICATION_BUBBLE_SETTINGS", "ACTION_CHANNEL_NOTIFICATION_SETTINGS"), actions)
        assertTrue("EXTRA_APP_PACKAGE" in code, "the settings page is asked for with this app's package")
    }

    private fun callArguments(code: String, opening: String): List<String> {
        val found = mutableListOf<String>()
        var from = code.indexOf(opening)
        while (from >= 0) {
            var depth = 1
            var i = from + opening.length
            while (i < code.length && depth > 0) {
                if (code[i] == '(') depth++ else if (code[i] == ')') depth--
                i++
            }
            found += code.substring(from + opening.length, maxOf(from + opening.length, i - 1))
            from = code.indexOf(opening, i)
        }
        return found
    }

    @Test
    fun everyPendingIntentIsMadeInOneFileAndEachCallHasImmutableFlagsExceptTheTwoAnnotatedMutableOnes() {
        val pendingCall = Regex("""\bPendingIntent\.get\w+\(|\bgetPendingIntent\(""")
        val owners = allSources.filter { pendingCall.containsMatchIn(withoutComments(it.readText())) }

        assertEquals(listOf("AutomationIntents.kt", "PendingIntents.kt", "TorIntents.kt"), owners.map { it.name }.sorted(), "PendingIntents are made in messages/notify/PendingIntents.kt, route/tor/TorIntents.kt and automation/AutomationIntents.kt only")
        val raw = File(appDir, "src/main/kotlin/pl/hejtownik/android/messages/notify/PendingIntents.kt").readText()
        val code = withoutComments(raw)


        val mutableConstants = setOf("MUTABLE_REPLY_FLAGS", "MUTABLE_BUBBLE_FLAGS")
        val definitions = Regex("""const val (\w*FLAGS)\s*=\s*([^\n]*)""").findAll(code).associate { it.groupValues[1] to it.groupValues[2] }
        assertTrue("FLAGS" in definitions, "PendingIntents.kt defines FLAGS")
        assertTrue("FLAG_IMMUTABLE" in definitions.getValue("FLAGS") && "MUTABLE" !in definitions.getValue("FLAGS").replace("FLAG_IMMUTABLE", ""), "FLAGS is immutable")
        for ((name, value) in definitions) {
            if (name == "FLAGS") continue
            assertTrue(name in mutableConstants, "$name: the only other flag constants are $mutableConstants")
            assertTrue("FLAG_MUTABLE" in value, "$name is the mutable one")
            val annotated = Regex("""//\s*MUTABLE:[^\n]*\n\s*(private\s+)?const val $name\b""").containsMatchIn(raw)
            assertTrue(annotated, "$name needs a '// MUTABLE: why' comment on the line above it")
        }
        assertTrue(definitions.keys.count { it != "FLAGS" } <= 2, "at most two mutable PendingIntents (the reply and the bubble)")
        assertFalse(Regex("""FLAG_MUTABLE""").containsMatchIn(code.replace(Regex("""const val MUTABLE_\w+\s*=[^\n]*"""), "")), "FLAG_MUTABLE appears only in an annotated constant")
        assertFalse(Regex("""FLAG_ALLOW_UNSAFE_IMPLICIT_INTENT""").containsMatchIn(code))


        val calls = listOf("PendingIntent.getActivity(", "PendingIntent.getBroadcast(", "PendingIntent.getService(", "PendingIntent.getActivities(", ".getPendingIntent(")
            .flatMap { opening -> callArguments(code, opening).map { opening to it } }
        assertTrue(calls.isNotEmpty(), "the scan must reach the PendingIntent calls")
        for ((_, arguments) in calls) {
            val last = arguments.substringAfterLast(',').trim()
            assertTrue(last == "FLAGS" || last in mutableConstants, "a PendingIntent call must end with FLAGS (or an annotated mutable constant), found '$last' in ($arguments)")
        }


        assertEquals(mutableConstants, definitions.keys - "FLAGS", "both annotated mutable constants exist, and nothing else")
        val mutableCalls = calls.filter { (_, arguments) -> arguments.substringAfterLast(',').trim() in mutableConstants }
        assertEquals(2, mutableCalls.size, "exactly two mutable PendingIntent usages: the reply and the bubble")
        val reply = mutableCalls.single { (_, arguments) -> arguments.trim().endsWith("MUTABLE_REPLY_FLAGS") }
        val bubble = mutableCalls.single { (_, arguments) -> arguments.trim().endsWith("MUTABLE_BUBBLE_FLAGS") }
        assertEquals("PendingIntent.getBroadcast(", reply.first, "the quick reply is a broadcast to its receiver")
        assertTrue("MessageReplyReceiver" in code.substringAfter("private fun reply(").substringBefore("private fun markRead("), "the mutable reply intent is addressed to the reply receiver")
        assertEquals("PendingIntent.getActivity(", bubble.first, "the bubble is an activity")
        assertTrue("ConversationActivity" in code.substringAfter("private fun bubble(").substringBefore("private fun identity("), "the mutable bubble intent is addressed to the conversation activity")
        assertEquals(2, Regex("""FLAG_MUTABLE""").findAll(code).count(), "FLAG_MUTABLE is written exactly twice: one per annotated constant")
        assertFalse(Regex("""\bhashCode\(\)""").containsMatchIn(code), "the hash code of a uuid is never a request code (spec 16.2)")
        assertTrue(Regex("""\bsetData\(""").containsMatchIn(code), "every conversation PendingIntent gets its identity through the data of the intent (spec 16.2)")
    }

    @Test
    fun theTorStopActionNeedsAnUnlockedPhone() {

        val host = withoutComments(File(repoRoot, "android/tor-host/src/main/kotlin/pl/hejtownik/tor/TorHostService.kt").readText())
        val action = host.substringAfter("private fun stopAction(").substringBefore("private fun enterForeground(")
        assertTrue("setAuthenticationRequired(true)" in action, "the stop action requires authentication on API 31+")
        val receiver = withoutComments(File(appDir, "src/github/kotlin/pl/hejtownik/android/route/tor/TorStopReceiver.kt").readText())
        val onReceive = receiver.substringAfter("override fun onReceive(")
        assertTrue(onReceive.indexOf("isDeviceLocked") in 0 until onReceive.indexOf("disableAndThen"), "the receiver refuses while the device is locked, before it turns the route off")
        assertTrue("goAsync()" in onReceive, "the receiver holds the broadcast open until the route has settled")
    }

    @Test
    fun theTorIntentsAreExplicitImmutableAndInOneFile() {
        val file = File(appDir, "src/github/kotlin/pl/hejtownik/android/route/tor/TorIntents.kt")
        assertTrue(file.isFile, "route/tor/TorIntents.kt must exist in the github flavor")
        val code = withoutComments(file.readText())
        val bad = Regex("""ACTION_VIEW|ACTION_SEND|createChooser|\bUri\.parse\(|"(file|https?|intent|mailto|content|javascript|tel|sms):|setPackage\(|FLAG_GRANT|parseUri\(|Intent\.getIntent|\.putExtra\(|\.setData\(|FLAG_MUTABLE|sendBroadcast""")
        assertTrue(bad.find(code) == null, "TorIntents.kt: no URL, no viewer, no data, no extra, no mutable PendingIntent (${bad.find(code)?.value})")
        for (create in Regex("""\bIntent\(([^)]*)\)""").findAll(code)) {

            assertTrue(create.groupValues[1].isBlank() || Regex("""\w+,\s*\w+::class\.java""").containsMatchIn(create.groupValues[1]), "TorIntents.kt: Intent(${create.groupValues[1]}) must be explicit")
        }
        assertTrue(Regex("""\.setClassName\(context\.packageName,\s*TorHostComponents\.HOST_CLASS\)""").containsMatchIn(code), "the host intent names our own package and the host class")
        val calls = listOf("PendingIntent.getActivity(", "PendingIntent.getBroadcast(").flatMap { opening -> callArguments(code, opening).map { opening to it } }
        assertEquals(2, calls.size, "exactly two PendingIntents: the stop action and the open tap")
        for ((_, arguments) in calls) assertEquals("FLAGS", arguments.trim().removeSuffix(",").substringAfterLast(',').trim(), "a Tor PendingIntent ends with FLAGS ($arguments)")
        assertTrue(Regex("""const val FLAGS\s*=\s*PendingIntent\.FLAG_IMMUTABLE\b[^\n]*""").containsMatchIn(code) && "MUTABLE" !in code.replace("FLAG_IMMUTABLE", ""), "FLAGS is immutable")
    }



    @Test
    fun backupRulesExcludeTheMessagesStateAndWorkManagersDatabase() {
        val store = withoutComments(File(appDir, "src/main/kotlin/pl/hejtownik/android/messages/DataStoreMessagingState.kt").readText())
        assertTrue("\"hejtownik_messages_state\"" in store, "the state file is named hejtownik_messages_state")
        for (name in listOf("backup_rules.xml", "data_extraction_rules.xml")) {
            val rules = File(appDir, "src/main/res/xml/$name").readText()
            for (path in listOf("datastore/hejtownik_messages_state.preferences_pb", "datastore/hejtownik_messages_state.preferences_pb.tmp")) {
                assertTrue("""domain="file" path="$path"""" in rules, "$name must exclude $path")
            }
            for (path in listOf("androidx.work.workdb", "androidx.work.workdb-shm", "androidx.work.workdb-wal")) {
                assertTrue("""domain="database" path="$path"""" in rules, "$name must exclude the database file $path")
            }
        }
        val extraction = File(appDir, "src/main/res/xml/data_extraction_rules.xml").readText()
        assertTrue(Regex("""<exclude\s+domain="database"\s+path="androidx\.work\.workdb"\s*/>""").findAll(extraction).count() >= 2, "excluded from cloud-backup AND device-transfer")
        assertTrue(Regex("""<exclude\s+domain="file"\s+path="datastore/hejtownik_messages_state\.preferences_pb"\s*/>""").findAll(extraction).count() >= 2, "excluded from cloud-backup AND device-transfer")
    }

    @Test
    fun theFakeEndpointAndItsPlaceholderTokenExistInTheDebugSourceSetOnly() {

        for (dir in listOf("src/main", "src/release", "src/github", "src/play")) {
            for (file in kotlinSources(File(appDir, dir))) {
                val text = file.readText()
                assertFalse("placeholder-not-a-token" in text || "fakeMessagingModule" in text, "${file.path}: the fake endpoint and its placeholder token are debug-only")
            }
        }
        val fake = File(appDir, "src/debug/kotlin/pl/hejtownik/android/messages/FakeMessagingEndpoint.kt").readText()
        assertTrue("single<HttpClient>" in fake && "no real network" in fake, "fake mode binds a client that reaches nothing")
    }

    @Test
    fun nothingIsEverPutIntoWorkManagersData() {
        val data = Regex("""\bworkDataOf\(|\bData\.Builder\(|\.setInputData\(|\bsetProgress(Async)?\b""")
        for (file in allSources) {
            val hit = data.find(withoutComments(file.readText()))
            assertTrue(hit == null, "${file.path}: nothing goes into WorkManager Data (${hit?.value}): the worker reads its state from the stores (spec 6.2, 16.9)")
        }
    }



    private fun mainFile(relative: String): String = withoutComments(File(appDir, "src/main/kotlin/pl/hejtownik/android/$relative").readText())

    @Test
    fun theTwoReceiversAndTheConversationActivityAreDeclaredNotExportedWithoutIntentFiltersAndTheActivityIsEmbeddable() {
        val source = File(appDir, "src/main/AndroidManifest.xml").readText()
        for (name in listOf(".messages.MessageReplyReceiver", ".messages.MessageMarkReadReceiver")) {
            val element = Regex("""<receiver\b[^>]*android:name="${Regex.escape(name)}"[^>]*?/?>""", RegexOption.DOT_MATCHES_ALL).find(source)?.value
            assertTrue(element != null, "$name is declared in the source manifest")
            assertTrue("""android:exported="false"""" in element, "$name must be exported=false")
        }
        val activity = Regex("""<activity\b[^>]*android:name="\.ConversationActivity"[^>]*?/?>""", RegexOption.DOT_MATCHES_ALL).find(source)?.value
        assertTrue(activity != null, "ConversationActivity is declared")
        for (attribute in listOf("""android:exported="false"""", """android:allowEmbedded="true"""", """android:resizeableActivity="true"""", """android:documentLaunchMode="always"""", """android:taskAffinity=""""")) {
            assertTrue(attribute in activity, "ConversationActivity needs $attribute (spec 8.4)")
        }
        assertFalse(Regex("""setShowWhenLocked|setTurnScreenOn|showWhenLocked|turnScreenOn""").containsMatchIn(source + mainFile("ConversationActivity.kt")), "no wake of a locked screen (spec 16.14)")
    }

    @Test
    fun theReceiversAndTheirHandlersNeverQueueLogOrReputTheTextOfAReply() {
        val reply = mainFile("messages/MessageReplyReceiver.kt")
        val markRead = mainFile("messages/MessageMarkReadReceiver.kt")
        for ((name, code) in listOf("MessageReplyReceiver.kt" to reply, "MessageMarkReadReceiver.kt" to markRead)) {
            assertFalse(Regex("""androidx\.work|WorkManager|OneTimeWork|PeriodicWork|\benqueue""").containsMatchIn(code), "$name: a reply or a mark-read is never queued in WorkManager (spec 16.12)")
            assertFalse(Regex("""\bIntent\(|\.putExtra\(|\.putExtras\(|\.setData\(|\.setAction\(|sendBroadcast|startActivity|\bPendingIntent\b""").containsMatchIn(code.replace(Regex("""\(context: Context, intent: Intent\)"""), "")), "$name: nothing is put into an Intent")
            assertFalse(Regex("""\bLog\.|\bprintln\(|printStackTrace|Timber|\blogger\b""").containsMatchIn(code), "$name: nothing is logged")

            val onReceive = code.substringAfter("override fun onReceive(").substringBefore("private companion object")
            val goAsync = onReceive.indexOf("goAsync()")
            val tryAt = onReceive.indexOf("try {")
            val lookup = onReceive.indexOf("get<")
            val finallyAt = onReceive.indexOf("finally {")
            assertTrue(goAsync in 0 until tryAt, "$name: goAsync() comes before the try")
            assertTrue(lookup > tryAt && tryAt >= 0, "$name: the handler is looked up INSIDE the try, so a failure there cannot skip finish()")
            assertTrue(finallyAt > lookup && onReceive.substring(finallyAt).substringBefore("}").contains("pending.finish()"), "$name: pending.finish() is inside the finally block")
            assertEquals(1, Regex("""pending\.finish\(\)""").findAll(onReceive).count(), "$name: finished exactly once, in the finally")
            assertTrue("checkStrict(" in code, "$name: the handler uses the strict guard")
            assertFalse(Regex("""ReceiverGuard\.check\(""").containsMatchIn(code), "$name: the lenient guard is for screens only")

            val handle = code.substringAfter("suspend fun handle(").substringBefore("companion object")
            assertTrue(Regex("""withTimeout\(totalTimeoutMillis\)\s*\{\s*run\(""").containsMatchIn(handle), "$name: handle() wraps the whole run (restore included) in withTimeout(totalTimeoutMillis)")
            assertTrue(Regex("""const val TOTAL_TIMEOUT_MILLIS = 8_500L""").containsMatchIn(code), "$name: the overall deadline is ~8.5 s")
        }

        val readers = allSources.filter { Regex("""getResultsFromIntent|getCharSequence\(REPLY_INPUT_KEY""").containsMatchIn(withoutComments(it.readText())) }
        assertEquals(listOf("MessageReplyReceiver.kt"), readers.map { it.name })
        assertEquals(1, Regex("""getResultsFromIntent""").findAll(reply).count(), "read once")
    }

    @Test
    fun theShortcutAdapterKeepsShortcutsOutOfTheShareSheetAndEnumeratesEverythingOnCleanup() {
        val adapter = mainFile("messages/notify/ShortcutAdapter.kt")
        assertFalse(Regex("""setCategories|CATEGORY_SHARE_TARGET|ShareTarget|setIntents""").containsMatchIn(adapter), "no share-target category: never in the share sheet (spec 16.6)")
        assertTrue("setLongLived(" in adapter && "setPerson(" in adapter && "setLocusId(" in adapter)
        assertFalse("setExcludedFromSurfaces" in adapter || "SURFACE_LAUNCHER" in adapter, "launcher exclusion breaks the conversation shortcut on API 36 (emulator, S4): the shortcut becomes invalid for the notification service")
        for (flag in listOf("FLAG_MATCH_DYNAMIC", "FLAG_MATCH_CACHED", "FLAG_MATCH_PINNED")) assertTrue(flag in adapter, "cleanup enumerates $flag")
        assertTrue("removeLongLivedShortcuts" in adapter && "removeAllDynamicShortcuts" in adapter && "disableShortcuts" in adapter)
        assertTrue("pushDynamicShortcut" in adapter)
        val resources = File(appDir, "src/main/res").walkTopDown().filter { it.isFile && it.extension == "xml" }.map { it.readText() }.toList()
        assertTrue(resources.none { "<share-target" in it || "<shortcuts" in it }, "no static shortcuts, no share targets in resources")
        assertFalse("android.app.shortcuts" in File(appDir, "src/main/AndroidManifest.xml").readText(), "no static shortcuts declared")
        val policy = mainFile("messages/notify/ShortcutSpec.kt")
        assertTrue("""const val ID_PREFIX = "conv:"""" in policy)

        assertTrue("fun shortcutIntent(" in notifyFile("PendingIntents.kt"))
    }

    @Test
    fun theBubbleIsNeverAutoExpandedNorSuppressingAndTheActionsRequireAuthentication() {
        val adapter = mainFile("messages/notify/NotificationAdapter.kt")
        assertFalse(Regex("""setAutoExpandBubble\(\s*true""").containsMatchIn(adapter), "a bubble never pops open by itself")
        assertTrue("setAutoExpandBubble(bubble.autoExpand)" in adapter)
        val spec = mainFile("messages/notify/NotificationSpec.kt")
        assertTrue(Regex("""val autoExpand: Boolean = false""").containsMatchIn(spec) && Regex("""val suppressNotification: Boolean = false""").containsMatchIn(spec))
        assertEquals(2, Regex("""authenticationRequired = true""").findAll(spec).count(), "both actions require authentication")
        assertTrue("setAuthenticationRequired(spec.authenticationRequired)" in adapter)
        assertTrue("setAllowGeneratedReplies(spec.allowGeneratedReplies)" in adapter && "val allowGeneratedReplies: Boolean = false" in spec)

        for (file in allSources) {
            if (file.name == "BubbleSystem.kt") continue
            assertFalse(Regex("""areBubblesAllowed|bubblePreference|getBubblePreference""").containsMatchIn(withoutComments(file.readText())), "${file.path}: the system's bubble answer is only a hint (BubbleSystem.kt)")
        }
    }

    @Test
    fun theShellIsToldWhereToGoInMemoryAndTheExportedActivityLearnsNothingNew() {

        val pending = notifyFile("PendingIntents.kt")
        val start = pending.substringAfter("fun startShell()").substringBefore("private fun conversation(")
        assertTrue("Intent(context, MainActivity::class.java)" in start)
        assertFalse(Regex("""putExtra|setData|setAction|setType|setPackage|setClassName|setComponent\(null""").containsMatchIn(start), "startShell carries no data and no extra")
        val main = mainFile("MainActivity.kt")
        assertEquals(1, Regex("""getStringExtra\(""").findAll(main).count(), "MainActivity reads one extra (the Notifications word) and nothing else")
        assertFalse(Regex("""getIntExtra|getBooleanExtra|getLongExtra|getDoubleExtra|getFloatExtra|getCharSequenceExtra|getStringArrayExtra|getBundleExtra|hasExtra|getExtras|\.extras\b|getParcelableExtra|getSerializableExtra|getStringArrayListExtra""").containsMatchIn(main), "MainActivity reads no other extra of any type, and not the bundle")
        assertFalse(Regex("""\.data\b|dataString|getData|getParcelable|getSerializable|getExtras|\.extras""").containsMatchIn(main), "MainActivity reads no data and no bundle from its intent")
        assertTrue("ShellTarget" !in main, "the hand-over target is read from memory by the shell, never by the exported activity")
        val manifest = File(appDir, "src/main/AndroidManifest.xml").readText()
        val filters = Regex("""<intent-filter>(.*?)</intent-filter>""", RegexOption.DOT_MATCHES_ALL).findAll(manifest).map { it.groupValues[1] }.toList()
        assertEquals(3, filters.size, "the launcher filter, the share filter and the widget's APPWIDGET_UPDATE filter are the only intent filters of the app (no VIEW filter for links)")
        assertEquals(1, filters.count { "android.intent.action.MAIN" in it && "android.intent.category.LAUNCHER" in it })
        assertEquals(1, filters.count { Regex("""<action\s+android:name="android\.intent\.action\.SEND"\s*/>""").containsMatchIn(it) })
        assertEquals(1, filters.count { Regex("""<action\s+android:name="android\.appwidget\.action\.APPWIDGET_UPDATE"\s*/>""").containsMatchIn(it) && "<category" !in it && "<data" !in it })
    }

    private class Filter(val actions: Set<String>, val categories: Set<String>, val data: Set<String>)

    private fun intentFilters(variant: String): Map<String, List<Filter>> {
        val path = System.getProperty("merged.manifest.$variant")
        assertTrue(!path.isNullOrBlank(), "the system property merged.manifest.$variant is not set")
        val android = "http://schemas.android.com/apk/res/android"
        val root = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder().parse(File(path)).documentElement
        val found = mutableMapOf<String, List<Filter>>()
        val components = root.getElementsByTagName("*")
        for (i in 0 until components.length) {
            val element = components.item(i) as Element
            if (element.tagName !in setOf("activity", "activity-alias", "service", "receiver", "provider")) continue
            val filters = (0 until element.childNodes.length).map { element.childNodes.item(it) }.filter { it.nodeType == Node.ELEMENT_NODE && (it as Element).tagName == "intent-filter" }.map { node ->
                val children = (0 until node.childNodes.length).map { node.childNodes.item(it) }.filter { it.nodeType == Node.ELEMENT_NODE }.map { it as Element }
                Filter(
                    actions = children.filter { it.tagName == "action" }.map { it.getAttributeNS(android, "name") }.toSet(),
                    categories = children.filter { it.tagName == "category" }.map { it.getAttributeNS(android, "name") }.toSet(),
                    data = children.filter { it.tagName == "data" }.flatMap { d -> (0 until d.attributes.length).map { d.attributes.item(it) }.map { "${it.localName}=${it.nodeValue}" } }.toSet(),
                )
            }
            if (filters.isNotEmpty()) found[element.getAttributeNS(android, "name")] = filters
        }
        return found
    }

    @Test
    fun theMainActivityHasExactlyTheLauncherFilterAndTheOnePlainTextShareFilterInEveryVariant() {
        for (variant in variants) {
            val main = intentFilters(variant).getValue("pl.hejtownik.android.MainActivity")
            assertEquals(2, main.size, "$variant: two filters on MainActivity")
            val launcher = main.single { "android.intent.action.MAIN" in it.actions }
            assertEquals(setOf("android.intent.action.MAIN"), launcher.actions)
            assertEquals(setOf("android.intent.category.LAUNCHER"), launcher.categories)
            assertEquals(emptySet(), launcher.data)
            val share = main.single { "android.intent.action.SEND" in it.actions }
            assertEquals(setOf("android.intent.action.SEND"), share.actions, "$variant: SEND only, no SEND_MULTIPLE")
            assertEquals(setOf("android.intent.category.DEFAULT"), share.categories, "$variant: the DEFAULT category the share sheet asks for")
            assertEquals(setOf("mimeType=text/plain"), share.data, "$variant: plain text only, no image, no scheme, no host")
            val withSend = intentFilters(variant).filterValues { filters -> filters.any { f -> f.actions.any { it.startsWith("android.intent.action.SEND") } } }.keys
            assertEquals(setOf("pl.hejtownik.android.MainActivity"), withSend, "$variant: no other component takes a share")
        }
    }

    @Test
    fun theCleanupReachesNotificationsShortcutsAndDraftsAndRunsBeforeTheSessionGoes() {
        val coordinator = mainFile("messages/MessagingCoordinator.kt")
        assertTrue("interface MessagingCleanup" in coordinator && "fun removeShortcutsAndDrafts()" in coordinator)
        assertEquals(3, Regex("""cleanup\.removeShortcutsAndDrafts\(\)""").findAll(coordinator).count(), "logout (before the session), the logged-out reconcile and an account change")
        val beforeLogout = coordinator.substringAfter("suspend fun beforeLogout()").substringBefore("fun start()")
        assertTrue("cleanup.removeShortcutsAndDrafts()" in beforeLogout)
        assertTrue("ShortcutCleanup.run(shortcuts)" in coordinator && "drafts.clear()" in coordinator)
    }
}
