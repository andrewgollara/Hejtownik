package pl.hejtownik.android.watch

import pl.hejtownik.android.stripKotlinComments
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WatchGuardTest {
    private val appDir = File(checkNotNull(System.getProperty("user.dir"))).also {
        check(File(it, "build.gradle.kts").exists()) { "expected working dir android/app, got $it" }
    }
    private val main = File(appDir, "src/main")
    private val androidMain = File(main, "kotlin/pl/hejtownik/android")

    private fun sources(dir: File): List<Pair<String, String>> {
        check(dir.isDirectory) { "missing $dir" }
        return dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.map { it.name to stripKotlinComments(it.readText()) }.toList()
    }

    private fun appMain() = sources(androidMain)

    private val files = sources(File(androidMain, "watch")) + sources(File(androidMain, "ui/watch"))

    private val allowed = listOf(
        Regex("""androidx\.(compose|lifecycle|activity|annotation)\..*"""),
        Regex("""kotlin\..*"""),
        Regex("""kotlinx\.coroutines\..*"""),
        Regex("""java\.(time|util\.(Locale|UUID|concurrent\.atomic\.AtomicReference)|security\.(MessageDigest|SecureRandom)|io\.(ByteArrayOutputStream|InputStream))(\..*)?"""),
        Regex("""android\.view\.inputmethod\.(EditorInfo|InputConnection)"""),
        Regex("""javax\.crypto\.(Mac|spec\.SecretKeySpec)"""),
        Regex("""org\.koin\.compose\.viewmodel\.koinViewModel"""),
        Regex("""pl\.hejtownik\.android\.R"""),
        Regex("""pl\.hejtownik\.android\.(ui\.)?watch\..*"""),
        Regex("""pl\.hejtownik\.android\.account\.ViewerStore"""),
        Regex("""pl\.hejtownik\.android\.commandcenter\.(CommandCenterGate|ExceptionOutcome|WatchChange|WatchControls|WatchListState)"""),
        Regex("""pl\.hejtownik\.android\.ui\.(SecureWindowWhile|ShellSnackbarHost)"""),
        Regex("""pl\.hejtownik\.android\.ui\.common\.LoadingPanel"""),
        Regex("""pl\.hejtownik\.android\.ui\.route\.(LeaveKind|LocalExternalLeave)"""),
        Regex("""pl\.hejtownik\.core\.watch\.[A-Za-z]\w*"""),
        Regex("""pl\.hejtownik\.designsystem\..*"""),
    )
    private val storeOnly = Regex("""pl\.hejtownik\.core\.auth\.SecretStore""")

    private val importLine = Regex("""^\s*import\s+([A-Za-z0-9_.]+(?:\.\*)?)(?:\s+as\s+\w+)?\s*$""")
    private val writtenOutInFull = Regex("""\b(?:pl|io|okhttp3|org|android|com|java|javax|net)\.(?:[A-Za-z_][A-Za-z0-9_]*\.)+[A-Za-z_][A-Za-z0-9_]*""")

    private fun isAllowed(name: String, file: String): Boolean {
        val patterns = if (file == "WatchListStore.kt") allowed + storeOnly else allowed
        if (name.endsWith(".*")) return patterns.any { it.matches(name.removeSuffix("*") + "Any") }
        val parts = name.split('.')
        return (parts.size downTo 1).any { n -> patterns.any { it.matches(parts.take(n).joinToString(".")) } }
    }

    private fun outsideTheAllowlist(sources: List<Pair<String, String>>): List<String> = sources.flatMap { (file, text) ->
        val names = mutableListOf<String>()
        for (line in text.lines()) {
            if (line.trimStart().startsWith("package ")) continue
            val imported = importLine.matchEntire(line)?.groupValues?.get(1)
            if (imported != null) names += imported else writtenOutInFull.findAll(line).forEach { names += it.value }
        }
        names.filterNot { isAllowed(it, file) }.map { "$file: $it" }
    }.distinct().sorted()

    private val sendsOrLogs = Regex("""HttpMethod\.|\b(callNoContent|callForReply|upload)\s*\(|\bLog\.[a-z]\(|\bprintln\(|\bprintStackTrace\(|\.log\(""")

    private fun sendingOrLogging(sources: List<Pair<String, String>>) = sources.filter { (_, t) -> sendsOrLogs.containsMatchIn(t) }.map { it.first }.sorted()

    private val keepsState = Regex("""\brememberSaveable\b|\bSavedStateHandle\b|\bonSaveInstanceState\b|\bParcelable\b|\bParcelize\b|\bBundle\b|\bSaver\b""")

    private fun keepingState(sources: List<Pair<String, String>>) = sources.filter { (_, t) -> keepsState.containsMatchIn(t) }.map { it.first }.sorted()

    private fun printingFields(sources: List<Pair<String, String>>) = sources.filter { (_, t) ->
        Regex("""\bdata class\b""").findAll(t).count() > Regex("""override fun toString""").findAll(t).count()
    }.map { it.first }.sorted()

    private fun namingTheSecretStore(sources: List<Pair<String, String>>) = sources.filter { (_, t) -> Regex("""\bSecretStore\b|\bSessionStore\b""").containsMatchIn(t) }.map { it.first }.sorted()

    private fun deletingTheStoredList(sources: List<Pair<String, String>>) = sources.filter { (_, t) -> Regex("""\bstore\.clear(All)?\(""").containsMatchIn(t) }.map { it.first }.sorted()

    private val touchesTheClipboard = Regex("""\bClipboard\w*|\bLocalClipboard\w*|\bClipEntry\b|\bClipData\b|\bgetSystemService\b""")

    private fun usingTheClipboard(sources: List<Pair<String, String>>) = sources.filter { (_, t) -> touchesTheClipboard.containsMatchIn(t) }.map { it.first }.sorted()

    private val secureWindow = Regex("""(?m)^\s*SecureWindowWhile\(secure = true\)\s*$""")

    private fun screensWithoutASecureWindow(sources: List<Pair<String, String>>) = sources.filter { (_, t) ->
        val isScreen = Regex("""\bfun\s+\w*Screen\s*\(""").containsMatchIn(t)
        (isScreen && !secureWindow.containsMatchIn(t)) || Regex("""SecureWindowWhile\(\s*secure\s*=\s*+(?!true\s*\))""").containsMatchIn(t)
    }.map { it.first }.sorted()

    private val interpolatesWords = Regex("""\$\{?\s*(?:entry|entries|list|draft|text|sample|note|exceptions|word|words)\b(?!\s*\.\s*(?:size|length|count\(\)|isEmpty\(\)))""")

    private fun interpolatingWords(sources: List<Pair<String, String>>) = sources.filter { (_, t) -> interpolatesWords.containsMatchIn(t) }.map { it.first }.sorted()

    private fun fieldsWithoutTheNoLearningKeyboard(sources: List<Pair<String, String>>): Boolean {
        val all = sources.joinToString("\n") { it.second }
        val fields = Regex("""\b(?:Outlined)?TextField\(""").findAll(all).count()
        val withOptions = Regex("""keyboardOptions = WordFieldKeyboard""").findAll(all).count()
        val wrapped = Regex("""WithoutPersonalizedLearning \{\s*Scaffold\(""").containsMatchIn(all)
        return fields != withOptions || (fields > 0 && !wrapped) || "privateImeOptions" in all || !Regex("""IME_FLAG_NO_PERSONALIZED_LEARNING""").containsMatchIn(all)
    }

    private fun unguardedWordsRow(group: String) = !(Regex("""if \(staff\) WordsRow\(actions\)""").findAll(group).count() == 1 && Regex("""\bWordsRow\(actions\)""").findAll(group).count() == 1)

    private fun missingTheRoleLossHandling(screen: String) = !(
        Regex("""WatchPhase\.Unavailable -> HejtoState\(""").containsMatchIn(screen) &&
            Regex("""if \(ui\.phase == WatchPhase\.Unavailable\) LaunchedEffect\(Unit\) \{ onRoleLost\(\) \}""").containsMatchIn(screen)
        )

    private fun logoutHookMissing(module: String): Boolean {
        val binding = module.substringAfter("viewModel {\n        RootViewModel(", "").substringBefore("\n    }")
        return !(
            Regex("""beforeLogout\s*=\s*\{\s*try\s*\{\s*get<MessagingCoordinator>\(\)\.beforeLogout\(\)\s*\}\s*finally\s*\{\s*get<WatchRuntime>\(\)\.deleteOnLogout\(\)\s*\}\s*\}""").containsMatchIn(binding)
            )
    }

    private fun keyNotSaltedHmac(store: String): Boolean {
        val keyOf = store.substringAfter("private suspend fun keyOf(", "").substringBefore("private suspend fun saltOfThisInstall")
        return !("Mac.getInstance(HMAC)" in keyOf && "SecretKeySpec(saltOfThisInstall()" in keyOf && "MessageDigest" !in keyOf && "SecureRandom()" in store && "SALT_KEY" in store)
    }

    @Test
    fun thePackagesNameNothingOutsideTheirAllowlist() {
        assertTrue(files.size >= 10, "the scan must find the store, the runtime and the editor: ${files.map { it.first }}")
        assertEquals(emptyList<String>(), outsideTheAllowlist(files))
    }

    @Test
    fun nothingIsSentOrLogged() {
        assertEquals(emptyList<String>(), sendingOrLogging(files))
    }

    @Test
    fun noWordGoesIntoASavedState() {
        assertEquals(emptyList<String>(), keepingState(files))
    }

    @Test
    fun noClassPrintsItsFields() {
        assertEquals(emptyList<String>(), printingFields(files))
    }

    @Test
    fun onlyTheStoreClassNamesTheSecretStore() {
        assertEquals(listOf("WatchListStore.kt"), namingTheSecretStore(files))
    }

    @Test
    fun theStoredListIsDeletedOnlyByTheRuntimesExplicitClearAndTheLogoutHook() {
        assertEquals(listOf("WatchRuntime.kt"), deletingTheStoredList(files))
        val runtime = files.first { it.first == "WatchRuntime.kt" }.second
        assertEquals(3, Regex("""store\.clear(All)?\(""").findAll(runtime).count(), "the explicit clear and the logout deletion (by name, or all), nothing else")
        assertTrue(Regex("""suspend fun clear\(\): WatchUpdate = lock\.withLock""").containsMatchIn(runtime))
        assertTrue(Regex("""suspend fun deleteOnLogout\(\)""").containsMatchIn(runtime))
        val callers = appMain().filter { (_, t) -> Regex("""\.deleteOnLogout\(""").containsMatchIn(t) }.map { it.first }
        assertEquals(listOf("AppModule.kt"), callers, "only the logout path of the composition root asks for it")
    }

    @Test
    fun aPersonsOwnLogoutDeletesTheList() {
        assertTrue(!logoutHookMissing(stripKotlinComments(File(androidMain, "di/AppModule.kt").readText())), "RootViewModel.beforeLogout deletes the list, also when the messaging cleanup throws")
    }

    @Test
    fun theSettingsEntryIsForModeratorsOnly() {
        val group = stripKotlinComments(File(androidMain, "ui/settings/CommandCenterGroup.kt").readText())
        assertTrue(!unguardedWordsRow(group), "the way into the word list is shown to staff only")
        val screen = files.first { it.first == "WatchEditorScreen.kt" }.second
        assertTrue(!missingTheRoleLossHandling(screen), "a stack restored without the role shows the unavailable state and leaves at once")
    }

    @Test
    fun everyScreenHoldsTheWindowSecureAndNothingTurnsItOff() {
        assertTrue(files.any { it.first == "WatchEditorScreen.kt" })
        assertEquals(emptyList<String>(), screensWithoutASecureWindow(files))
    }

    @Test
    fun everyWordFieldAsksTheKeyboardNotToLearn() {
        assertTrue(!fieldsWithoutTheNoLearningKeyboard(files))
    }

    @Test
    fun theClipboardIsNeverTouched() {
        assertEquals(emptyList<String>(), usingTheClipboard(files))
    }

    @Test
    fun noWordIsInterpolatedIntoAString() {
        assertEquals(emptyList<String>(), interpolatingWords(files))
    }

    @Test
    fun theListStaysOutOfBackupsAndTransfers() {
        for (name in listOf("backup_rules.xml", "data_extraction_rules.xml")) {
            val xml = File(main, "res/xml/$name").readText()
            assertTrue("datastore/hejtownik_secrets.preferences_pb\"" in xml, "$name leaves the secrets file out")
        }
    }

    @Test
    fun theBindingsAreTheSecretStoreAndTheRuntimeAndNothingElse() {
        val module = stripKotlinComments(File(androidMain, "di/AppModule.kt").readText())
        assertTrue(Regex("""single<WatchListStore>\s*\{\s*SecretWatchListStore\(get<SecretStore>\(\)\)\s*\}""").containsMatchIn(module))
        assertTrue(Regex("""single\s*\{\s*WatchRuntime\(store = get\(\), viewer = get\(\), clock = kotlin\.time\.Clock\.System, scope = get\(named\(APPLICATION_SCOPE\)\)\)\s*\}""").containsMatchIn(module))
        assertTrue(Regex("""viewModel\s*\{\s*WatchEditorViewModel\(runtime = get\(\)\)\s*\}""").containsMatchIn(module))
    }

    @Test
    fun theStoreKeyIsASaltedHmacAndNeverTheName() {
        assertTrue(!keyNotSaltedHmac(files.first { it.first == "WatchListStore.kt" }.second))
    }

    @Test
    fun mutationsAreCaught() {
        fun refused(file: String, line: String) = outsideTheAllowlist(listOf(file to line)).isNotEmpty()
        val broken = mapOf(
            "the API client" to "import pl.hejtownik.core.api.HejtoApi",
            "a Ktor client" to "import io.ktor.client.HttpClient",
            "OkHttp" to "import okhttp3.OkHttpClient",
            "a repository" to "import pl.hejtownik.core.repository.PostRepository",
            "a moderation write" to "import pl.hejtownik.core.moderation.HejtoModerationWrites",
            "the live reads" to "import pl.hejtownik.core.livewatch.source.LiveReads",
            "the command center route" to "import pl.hejtownik.android.ui.moderation.CommandCenterRoute",
            "the secret store in the runtime" to "import pl.hejtownik.core.auth.SecretStore",
            "settings" to "import pl.hejtownik.android.settings.LocalSettingsStore",
            "a Context" to "import android.content.Context",
            "an Intent" to "import android.content.Intent",
            "a clipboard clip" to "import android.content.ClipData",
            "a network class" to "import java.net.URL",
            "a file" to "import java.io.File",
            "an Intent written out in full" to "val i = android.content.Intent(action)",
            "a wildcard over the app" to "import pl.hejtownik.android.account.*",
            "a wildcard over core" to "import pl.hejtownik.core.api.*",
            "the sessions" to "import pl.hejtownik.android.commandcenter.CommandCenterSessions",
            "the hits" to "import pl.hejtownik.core.livewatch.hits.WatchHits",
            "the session itself" to "import pl.hejtownik.android.commandcenter.CommandCenterSession",
        )
        for ((what, line) in broken) assertTrue(refused("WatchRuntime.kt", line), "the allowlist must refuse $what")
        assertTrue(!refused("WatchListStore.kt", "import pl.hejtownik.core.auth.SecretStore"), "the store class may name the secret store")
        assertTrue(refused("WatchListStore.kt", "import pl.hejtownik.core.api.HejtoApi"), "even the store class names no API")
        for (line in listOf("import pl.hejtownik.android.commandcenter.WatchControls", "import pl.hejtownik.core.watch.WatchMatcher", "import androidx.compose.material3.Text", "import pl.hejtownik.android.R", "import pl.hejtownik.designsystem.component.HejtoState", "import java.security.MessageDigest")) {
            assertTrue(!refused("A.kt", line), "the allowlist must accept: $line")
        }
        assertEquals(listOf("C.kt"), sendingOrLogging(listOf("C.kt" to "api.call(HttpMethod.Post, path)")))
        assertEquals(listOf("C.kt"), sendingOrLogging(listOf("C.kt" to "Log.d(\"x\", text)")))
        assertEquals(listOf("C.kt"), sendingOrLogging(listOf("C.kt" to "println(entry)")))
        assertEquals(listOf("C.kt"), sendingOrLogging(listOf("C.kt" to "logger.log(word)")))
        assertEquals(emptyList<String>(), sendingOrLogging(listOf("C.kt" to "val reads = clock.now()")))
        assertEquals(listOf("D.kt"), keepingState(listOf("D.kt" to "var text by rememberSaveable { mutableStateOf(\"\") }")))
        assertEquals(listOf("D.kt"), keepingState(listOf("D.kt" to "class Vm(private val handle: SavedStateHandle)")))
        assertEquals(emptyList<String>(), keepingState(listOf("D.kt" to "var text by remember { mutableStateOf(\"\") }")))
        assertEquals(listOf("E.kt"), printingFields(listOf("E.kt" to "data class Entry(val text: String)")))
        assertEquals(emptyList<String>(), printingFields(listOf("E.kt" to "data class Entry(val text: String) {\n override fun toString() = \"x\"\n}")))
        assertEquals(listOf("F.kt"), namingTheSecretStore(listOf("F.kt" to "class Runtime(val secrets: SecretStore)")))
        assertEquals(listOf("G.kt"), deletingTheStoredList(listOf("G.kt" to "store.clear(account)")))
        for (line in listOf("val c = LocalClipboard.current", "val m = LocalClipboardManager.current", "val e = ClipEntry(data)", "val d = ClipData.newPlainText(a, b)", "val s = context.getSystemService(Context.X)", "ClipboardManager::class.java")) {
            assertEquals(listOf("H.kt"), usingTheClipboard(listOf("H.kt" to line)), line)
        }
        assertEquals(emptyList<String>(), usingTheClipboard(listOf("H.kt" to "val shared = context.shareText(text, title)")))
        val secure = "fun WatchEditorScreen() {\n    SecureWindowWhile(secure = true)\n}"
        assertEquals(emptyList<String>(), screensWithoutASecureWindow(listOf("S.kt" to secure)))
        assertEquals(listOf("S.kt"), screensWithoutASecureWindow(listOf("S.kt" to "fun WatchEditorScreen() {\n    val x = 1\n}")), "no secure window")
        assertEquals(listOf("S.kt"), screensWithoutASecureWindow(listOf("S.kt" to "fun WatchEditorScreen() {\n    SecureWindowWhile(secure = false)\n}")), "turned off")
        assertEquals(listOf("S.kt"), screensWithoutASecureWindow(listOf("S.kt" to "fun WatchEditorScreen() {\n    SecureWindowWhile(secure = open)\n}")), "conditional")
        assertEquals(listOf("S.kt"), screensWithoutASecureWindow(listOf("S.kt" to "fun WatchEditorScreen() {\n    if (x) SecureWindowWhile(secure = true)\n}")), "not unconditional")
        assertEquals(listOf("S.kt"), screensWithoutASecureWindow(listOf("S.kt" to stripKotlinComments("fun WatchEditorScreen() {\n    // SecureWindowWhile(secure = true)\n}"))), "only in a comment")
        assertEquals(listOf("W.kt"), interpolatingWords(listOf("W.kt" to "\"entry=\$entry\"")))
        assertEquals(listOf("W.kt"), interpolatingWords(listOf("W.kt" to "\"\${list.entries}\"")))
        assertEquals(listOf("W.kt"), interpolatingWords(listOf("W.kt" to "\"\${draft.text}\"")))
        assertEquals(emptyList<String>(), interpolatingWords(listOf("W.kt" to "\"rows=\${rows.size} \${list.size}\"")))
        val flag = "x(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)"
        val field = "WithoutPersonalizedLearning {\n Scaffold(\n OutlinedTextField(\n keyboardOptions = WordFieldKeyboard\n)\n$flag"
        assertTrue(!fieldsWithoutTheNoLearningKeyboard(listOf("F.kt" to field)))
        assertTrue(fieldsWithoutTheNoLearningKeyboard(listOf("F.kt" to field.replace("keyboardOptions = WordFieldKeyboard", ""))), "a field with its own options")
        assertTrue(fieldsWithoutTheNoLearningKeyboard(listOf("F.kt" to field.replace("WithoutPersonalizedLearning {", "Box {"))), "no intercept around the fields")
        assertTrue(fieldsWithoutTheNoLearningKeyboard(listOf("F.kt" to field + "\nPlatformImeOptions(privateImeOptions = \"nm\")")), "the private option that does nothing")
        assertTrue(fieldsWithoutTheNoLearningKeyboard(listOf("F.kt" to field.replace(flag, ""))), "the flag is gone")
        val row = "if (staff) WordsRow(actions)"
        assertTrue(!unguardedWordsRow(row))
        assertTrue(unguardedWordsRow("WordsRow(actions)"), "an unguarded call")
        assertTrue(unguardedWordsRow("$row\nWordsRow(actions)"), "a second, unguarded call")
        assertTrue(unguardedWordsRow("if (open) WordsRow(actions)"), "guarded by something else")
        val gone = "WatchPhase.Unavailable -> HejtoState(\nif (ui.phase == WatchPhase.Unavailable) LaunchedEffect(Unit) { onRoleLost() }"
        assertTrue(!missingTheRoleLossHandling(gone))
        assertTrue(missingTheRoleLossHandling("WatchPhase.Unavailable -> HejtoState("), "no leaving on role loss")
        assertTrue(missingTheRoleLossHandling("if (ui.phase == WatchPhase.Unavailable) LaunchedEffect(Unit) { onRoleLost() }"), "no unavailable state")
        val hooked = "viewModel {\n        RootViewModel(\n            beforeLogout = {\n                try {\n                    get<MessagingCoordinator>().beforeLogout()\n                } finally {\n                    get<WatchRuntime>().deleteOnLogout()\n                }\n            },\n        )\n    }"
        assertTrue(!logoutHookMissing(hooked))
        assertTrue(logoutHookMissing(hooked.replace("get<WatchRuntime>().deleteOnLogout()", "")), "no deletion")
        assertTrue(logoutHookMissing(hooked.replace("finally", "catch (e: Exception)")), "a throwing cleanup would skip the deletion")
        assertTrue(logoutHookMissing("viewModel {\n        RootViewModel(\n            beforeLogout = { get<MessagingCoordinator>().beforeLogout() },\n        )\n    }"), "the old binding")
        val keyed = "private suspend fun keyOf(a: String): String {\n val mac = Mac.getInstance(HMAC)\n mac.init(SecretKeySpec(saltOfThisInstall() ?: return null, HMAC))\n}\nprivate suspend fun saltOfThisInstall() = SecureRandom() SALT_KEY"
        assertTrue(!keyNotSaltedHmac(keyed))
        assertTrue(keyNotSaltedHmac(keyed.replace("Mac.getInstance(HMAC)", "MessageDigest.getInstance(\"SHA-256\")")), "a bare hash")
        assertTrue(keyNotSaltedHmac(keyed.replace("SecretKeySpec(saltOfThisInstall()", "SecretKeySpec(fixed")), "a salt that is not the install's")
    }
}
