package pl.hejtownik.android.commandcenter

import pl.hejtownik.android.stripKotlinComments
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WatchHitsGuardTest {
    private val appDir = File(checkNotNull(System.getProperty("user.dir"))).also {
        check(File(it, "build.gradle.kts").exists()) { "expected working dir android/app, got $it" }
    }
    private val rootDir = checkNotNull(appDir.parentFile?.parentFile)
    private val androidMain = File(appDir, "src/main/kotlin/pl/hejtownik/android")

    private fun text(file: File): Pair<String, String> {
        check(file.isFile) { "missing $file" }
        return file.name to stripKotlinComments(file.readText())
    }

    private fun sources(dir: File): List<Pair<String, String>> {
        check(dir.isDirectory) { "missing $dir" }
        return dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.map(::text).toList()
    }

    private val coreHits = sources(File(rootDir, "core/src/commonMain/kotlin/pl/hejtownik/core/livewatch/hits"))

    private fun globbed(dir: String, prefix: String) = File(androidMain, dir).listFiles { f -> f.isFile && f.name.startsWith(prefix) && f.extension == "kt" }.orEmpty().sortedBy { it.name }.map(::text)

    private val appFiles = globbed("commandcenter", "Watch") + globbed("ui/commandcenter", "Watch") +
        listOf("commandcenter/demo/DemoWatchControls.kt", "watch/RuntimeWatchControls.kt").map { text(File(androidMain, it)) }
    private val pipeline = coreHits + appFiles

    private val keepsOrSaves = Regex(
        """\bSecretStore\b|\bSessionStore\b|\bSharedPreferences\b|\bDataStore\b|\bPreferences\b|\brememberSaveable\b|\bSavedStateHandle\b|\bonSaveInstanceState\b|""" +
            """\bParcelable\b|\bParcelize\b|\bBundle\b|\bSaver\b|\bjava\.io\b|\bFile\(|\bkotlinx\.serialization\b|Clipboard\w*|\bClipData\b|\bWatchListStore\b""",
    )

    private fun keeping(files: List<Pair<String, String>>) = files.filter { (_, t) -> keepsOrSaves.containsMatchIn(t) }.map { it.first }.sorted()

    private val logs = Regex("""\bLog\.[a-z]\(|\bprintln\(|\bprintStackTrace\(|\.log\(|\bCoreLogger\b|\bTimber\b""")

    private fun logging(files: List<Pair<String, String>>) = files.filter { (_, t) -> logs.containsMatchIn(t) }.map { it.first }.sorted()

    private val wordNames = "text|matched|snippet|body|title|author|username|entryText|excerpt|reasons|members"
    private val words = Regex("""(?:\$\{?\s*|\+\s*)(?:\w+\.)*($wordNames)\b(?!\s*\.\s*(size|length|count\(\)|isEmpty\(\)))""")

    private fun toStringBodies(source: String): List<String> = Regex("""override\s+fun\s+toString\s*\(\s*\)""").findAll(source).map { m ->
        var i = m.range.last + 1
        while (i < source.length && source[i] != '=' && source[i] != '{') i++
        val from = i
        var depth = 0
        var quoted = false
        var last = ' '
        while (i < source.length) {
            val c = source[i]
            if (quoted) {
                if (c == '\\') i++ else if (c == '"') quoted = false
            } else when (c) {
                '"' -> quoted = true
                '(', '{', '[' -> depth++
                ')', '}', ']' -> { depth--; if (depth == 0 && source[from] == '{') { i++; break } }
                '\n' -> if (depth == 0 && source[from] != '{' && last !in "+=,.&|?:") break
            }
            if (!c.isWhitespace()) last = c
            i++
        }
        source.substring(from, minOf(i, source.length))
    }.toList()

    private fun toStringsNamingWords(files: List<Pair<String, String>>) = files.filter { (_, t) -> toStringBodies(t).any { words.containsMatchIn(it) } }.map { it.first }.sorted()

    private fun classBody(source: String, open: Int): String {
        var i = open
        var depth = 0
        while (i < source.length) {
            if (source[i] == '(') depth++ else if (source[i] == ')' && --depth == 0) break
            i++
        }
        i++
        val header = Regex("""\s*(?::[^\n{]*)?""").matchAt(source, i)
        val at = (header?.range?.last ?: (i - 1)) + 1
        if (at >= source.length || source[at] != '{') return ""
        var d = 0
        var k = at
        while (k < source.length) {
            if (source[k] == '{') d++ else if (source[k] == '}' && --d == 0) break
            k++
        }
        return source.substring(at, minOf(k + 1, source.length))
    }

    private fun dataClassesWithoutToString(files: List<Pair<String, String>>) = files.filter { (_, t) ->
        Regex("""\bdata class\s+\w+(?:<[^>]*>)?\s*\(""").findAll(t).any { m -> "override fun toString" !in classBody(t, m.range.last) }
    }.map { it.first }.sorted()

    private fun speakingUnclipped(files: List<Pair<String, String>>) = files.filter { (_, t) ->
        Regex("""snippet\.text\b(?!\.spokenSnippet\(\))""").containsMatchIn(t)
    }.map { it.first }.sorted()

    private val soundsOrNotifies = Regex("""\bMediaPlayer\b|\bSoundPool\b|\bToneGenerator\b|\bRingtone\w*|\bAudioManager\b|\bNotificationManager\b|\bNotificationCompat\b|\bVibrator\w*|\bVibrationEffect\b|\bHapticFeedbackConstants\b|\bplaySoundEffect\b|\bSoundEffectConstants\b|\bTextToSpeech\b|\bToast\b""")

    private fun soundy(files: List<Pair<String, String>>) = files.filter { (_, t) -> soundsOrNotifies.containsMatchIn(t) }.map { it.first }.sorted()

    private fun unguardedVibration(widget: String): Boolean {
        val calls = Regex("""performHapticFeedback\(""").findAll(widget).count()
        val guarded = "if (serial > seen && enabled && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))" in widget && "enabled = !paused" in widget
        return calls != 1 || !guarded
    }

    @Test
    fun noHitIsKeptInAStoreAPreferenceASavedStateOrAFile() {
        assertTrue(pipeline.size >= 12, "the scan must find the pipeline: ${pipeline.map { it.first }}")
        assertEquals(emptyList<String>(), keeping(pipeline))
    }

    @Test
    fun nothingOfThePipelineLogs() {
        assertEquals(emptyList<String>(), logging(pipeline))
    }

    @Test
    fun noToStringPrintsAWordAndEveryDataClassWritesItsOwn() {
        assertEquals(emptyList<String>(), toStringsNamingWords(pipeline))
        assertEquals(emptyList<String>(), dataClassesWithoutToString(pipeline))
    }

    @Test
    fun aScreenReaderGetsNoMoreOfASnippetThanTheRowShows() {
        assertEquals(emptyList<String>(), speakingUnclipped(pipeline.filter { it.first != "WatchFeedParts.kt" }))
    }

    @Test
    fun theAlertIsOneVibrationGuardedByTheScreenBeingInFrontAndNotPausedAndNeverASound() {
        assertEquals(emptyList<String>(), soundy(pipeline))
        val widget = appFiles.first { it.first == "WatchFeedWidget.kt" }.second
        assertEquals(false, unguardedVibration(widget))
        val others = pipeline.filter { it.first != "WatchFeedWidget.kt" }
        assertEquals(emptyList<String>(), others.filter { "performHapticFeedback" in it.second }.map { it.first })
    }

    @Test
    fun theSessionDropsTheHitsWhenItClosesAndHitsAreBuiltOnlyThroughTheScanSeam() {
        val session = stripKotlinComments(File(androidMain, "commandcenter/CommandCenterSession.kt").readText())
        assertTrue(Regex("""feed\.clear\(\)\s*hits\?\.close\(\)""").containsMatchIn(session), "closing the session clears the hits and ends the scan")
        val sessions = stripKotlinComments(File(androidMain, "commandcenter/CommandCenterSessions.kt").readText())
        assertTrue("HejtoLiveFetcher(reads, feed, clock, scan = hits" in sessions, "the real fetcher gets the hits as its scan seam and no request of its own")
        val everything = sources(androidMain)
        val constructors = everything.filter { (_, t) -> Regex("""\bWatchHits\(""").containsMatchIn(t) }.map { it.first }.sorted()
        assertEquals(listOf("WatchControls.kt"), constructors, "the hits are built in one place")
    }

    @Test
    fun mutationsAreCaught() {
        fun one(vararg lines: String) = listOf("A.kt" to stripKotlinComments(lines.joinToString("\n")))
        for (line in listOf(
            "val s = SecretStore()", "val p: SharedPreferences? = null", "var k by rememberSaveable { mutableStateOf(1) }", "val h: SavedStateHandle", "val b: Bundle",
            "import java.io.File", "val f = File(dir)", "val d = DataStore", "val c = ClipData", "class X : Parcelable", "val s = Saver", "val c = LocalClipboardManager.current",
        )) assertEquals(listOf("A.kt"), keeping(one(line)), "keeping: $line")
        assertEquals(emptyList<String>(), keeping(one("var shown by remember { mutableStateOf(1) }")))
        for (line in listOf("Log.d(\"x\", m)", "println(m)", "logger.log(\"x\")", "e.printStackTrace()", "val l: CoreLogger", "Timber.d(m)")) assertEquals(listOf("A.kt"), logging(one(line)), "logging: $line")
        assertEquals(listOf("A.kt"), toStringsNamingWords(one("class A { override fun toString(): String = \"A(\$text)\" }")))
        assertEquals(listOf("A.kt"), toStringsNamingWords(one("class A { override fun toString(): String = \"A(\" + snippet + \")\" }")))
        assertEquals(emptyList<String>(), toStringsNamingWords(one("class A { override fun toString(): String = \"A(members=\${members.size})\" }")))
        assertEquals(listOf("A.kt"), toStringsNamingWords(one("class A {", "    override fun toString(): String {", "        val n = 1", "        return \"A(\" + text + \")\"", "    }", "}")))
        assertEquals(listOf("A.kt"), toStringsNamingWords(one("class A { override fun toString(): String = \"A(\" +", "    \"\$author)\" }")))
        assertEquals(emptyList<String>(), toStringsNamingWords(one("class A { override fun toString(): String = \"A(\${members.size})\"", "    val text = 1", "}")))
        assertEquals(listOf("A.kt"), dataClassesWithoutToString(one("data class A(val text: String)")))
        assertEquals(listOf("A.kt"), dataClassesWithoutToString(one("data class A(val n: Int) { override fun toString(): String = \"A\" }", "data class B(val text: String) : Base()", "data class C(val n: Int)")))
        assertEquals(emptyList<String>(), dataClassesWithoutToString(one("data class A(val n: Int) : Base() {", "    override fun toString(): String = \"A\"", "}", "data class B(val n: Int, val m: Int = foo(1)) {", "    override fun toString(): String = \"B\"", "}")))
        assertEquals(emptyList<String>(), dataClassesWithoutToString(one("data class A(val n: Int) { override fun toString(): String = \"A\" }")))
        assertEquals(listOf("A.kt"), speakingUnclipped(one("contentDescription = card.snippet.text")))
        assertEquals(listOf("A.kt"), speakingUnclipped(one("val x = member.snippet.text.take(90)")))
        assertEquals(emptyList<String>(), speakingUnclipped(one("contentDescription = card.snippet.text.spokenSnippet()")))
        for (line in listOf("val m = MediaPlayer()", "val t = ToneGenerator(1, 2)", "val v: Vibrator", "NotificationCompat.Builder(c)", "val a: AudioManager", "view.playSoundEffect(x)", "val t = Toast.makeText(c, m, 0)", "val s: TextToSpeech", "SoundEffectConstants.CLICK")) assertEquals(listOf("A.kt"), soundy(one(line)), "sound: $line")
        val good = "if (serial > seen && enabled && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) { haptics.performHapticFeedback(x) }\nAlertHaptics(watch.alertSerial, enabled = !paused)"
        assertEquals(false, unguardedVibration(good))
        assertTrue(unguardedVibration(good.replace(" && enabled", "")), "a vibration while paused")
        assertTrue(unguardedVibration(good.replace(" && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)", "")), "a vibration out of sight")
        assertTrue(unguardedVibration(good + "\nhaptics.performHapticFeedback(y)"), "a second vibration call")
        assertTrue(unguardedVibration(good.replace("enabled = !paused", "enabled = true")), "the pause is not passed")
    }
}
