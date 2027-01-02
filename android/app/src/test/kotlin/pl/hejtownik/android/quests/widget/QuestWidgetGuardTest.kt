package pl.hejtownik.android.quests.widget

import pl.hejtownik.android.quests.QuestsViewModel
import pl.hejtownik.android.stripKotlinComments
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class QuestWidgetGuardTest {

    private val appDir = File(checkNotNull(System.getProperty("user.dir"))).also {
        check(File(it, "build.gradle.kts").exists()) { "expected working dir android/app, got $it" }
    }

    private val widgetDir = File(appDir, "src/main/kotlin/pl/hejtownik/android/quests/widget")

    private val widgetSources: List<File>
        get() = widgetDir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

    private fun code(name: String) = stripKotlinComments(widgetSources.single { it.name == name }.readText())

    private fun res(path: String) = File(appDir, "src/main/res/$path").readText()

    @Test
    fun theScanReachesTheWidgetSources() {
        val names = widgetSources.map { it.name }.toSet()
        for (expected in listOf("QuestWidgetRunner.kt", "QuestWidgetProvider.kt", "QuestWidgetViews.kt", "QuestWidgetWorker.kt", "QuestWidgetPublisher.kt", "DataStoreQuestWidgetStore.kt")) {
            assertTrue(expected in names, "the scan must reach $expected, found $names")
        }
    }

    @Test
    fun noWidgetSourceCanStartAQuestOrGiveAPiorun() {
        val forbidden = Regex("""\.start\(\)|\.like\(|\.unlike\(|toggleLike|likeComment|PostInteractions|QuestsViewModel|InteractionRunner|QuestRepository\b|PostRepository|HttpMethod\.Post""")
        for (file in widgetSources) assertTrue(forbidden.find(stripKotlinComments(file.readText())) == null, "${file.name}: the widget only reads and shows")
    }

    @Test
    fun theOneRequestIsTheListReadWithoutEverRefreshingTheSession() {
        val runner = code("QuestWidgetRunner.kt")
        assertTrue("quests.list(" in runner && "refreshOn401 = false" in runner)
        assertEquals(1, Regex("""\bquests\.\w+\(""").findAll(runner).count(), "the runner calls the repository once, to read")
        assertTrue("private val quests: QuestReader" in runner, "handed the reading half only")
        for (file in widgetSources.filter { it.name != "QuestWidgetRunner.kt" }) {
            assertFalse(Regex("""\.list\(""").containsMatchIn(stripKotlinComments(file.readText())), "${file.name} asks the server nothing")
        }
    }

    @Test
    fun aTapAnywhereIsOneExplicitPendingIntentWithAFixedActionAndNothingReadBack() {
        val views = code("QuestWidgetViews.kt")
        assertEquals(1, Regex("""setOnClickPendingIntent\(""").findAll(views).count())
        assertTrue("setOnClickPendingIntent(R.id.widget_root, pendingIntents.create(PendingIntentSpec.openQuests()))" in views)
        assertFalse(Regex("""setOnClickFillInIntent|setPendingIntentTemplate|RemoteViewsService|addView\(|setRemoteAdapter|\bIntent\(|putExtra""").containsMatchIn(views))
        val provider = code("QuestWidgetProvider.kt")
        assertFalse(Regex("""onReceive|getExtras|getStringExtra|getIntExtra|getAction|\.action\b|\.data\b""").containsMatchIn(provider), "the provider reads nothing from any intent itself")
        assertEquals(setOf("onUpdate", "onEnabled", "onDisabled"), Regex("""override fun (\w+)\(""").findAll(provider).map { it.groupValues[1] }.toSet())
    }

    @Test
    fun theLayoutHasNoControlOnlyTextAndBars() {
        val layout = res("layout/widget_quest.xml")
        val tags = Regex("""<(\w+)""").findAll(layout).map { it.groupValues[1] }.toSet()
        assertEquals(setOf("LinearLayout", "TextView", "ProgressBar"), tags)
        assertFalse(Regex("""android:clickable|android:onClick|android:focusable|android:longClickable""").containsMatchIn(layout), "nothing on it is a control of its own")
    }

    @Test
    fun theProviderInfoIsAHomeScreenWidgetWithNoConfigurationScreenAndASlowUpdatePeriod() {
        val info = res("xml/quest_widget_info.xml")
        assertTrue("""android:widgetCategory="home_screen"""" in info)
        assertFalse("android:configure" in info)
        assertFalse(Regex("""lockscreen|keyguard""").containsMatchIn(info))
        val period = Regex("""android:updatePeriodMillis="(\d+)"""").find(info)?.groupValues?.get(1)?.toLong()
        assertTrue(period != null && period >= 3_600_000L, "the system's own refresh redraws locally, at most hourly")
        assertTrue("""android:targetCellWidth="4"""" in info && """android:targetCellHeight="1"""" in info && """android:minResizeWidth="110dp"""" in info)
    }

    @Test
    fun theSnapshotFileIsOutOfEveryBackupAndDeviceTransfer() {
        assertEquals("hejtownik_quest_widget", DataStoreQuestWidgetStore.FILE_NAME)
        for (name in listOf("backup_rules.xml", "data_extraction_rules.xml")) {
            val xml = res("xml/$name")
            assertTrue("datastore/hejtownik_quest_widget.preferences_pb\"" in xml, "$name excludes the snapshot")
            assertTrue("datastore/hejtownik_quest_widget.preferences_pb.tmp\"" in xml, "$name excludes its temp file")
        }
        val extraction = res("xml/data_extraction_rules.xml")
        assertEquals(2, Regex("""<exclude\s+domain="file"\s+path="datastore/hejtownik_quest_widget\.preferences_pb"\s*/>""").findAll(extraction).count(), "cloud backup and device transfer")
    }

    @Test
    fun theWidgetsWordsNeverSpeakOfAutomation() {
        val text = res("values/strings_quest_widget.xml")
        assertFalse(Regex("""(?i)automat|bot\b|samoczynn|w tle""").containsMatchIn(text))
    }

    @Test
    fun theDataFileHoldsOnlyTheNamedSnapshotFieldsAndCounters() {
        val store = code("DataStoreQuestWidgetStore.kt")
        val keys = Regex("""PreferencesKey\("(\w+)"\)""").findAll(store).map { it.groupValues[1] }.toSet()
        assertEquals(setOf("kind", "account", "title", "progress", "threshold", "ends_at", "offer_at", "written_at", "failed", "day", "requests_today", "not_before"), keys)
    }

    private fun appClasses(): List<Class<*>> {
        val location = File(QuestsViewModel::class.java.protectionDomain.codeSource.location.toURI())
        val loader = QuestsViewModel::class.java.classLoader
        val names = if (location.isDirectory) {
            location.walkTopDown().filter { it.isFile && it.extension == "class" }.map { it.relativeTo(location).invariantSeparatorsPath }.toList()
        } else {
            java.util.zip.ZipFile(location).use { zip -> zip.entries().asSequence().map { it.name }.filter { it.endsWith(".class") }.toList() }
        }
        return names.filter { it.startsWith("pl/hejtownik/android/quests/widget/") }.mapNotNull { entry ->
            try {
                Class.forName(entry.removeSuffix(".class").replace('/', '.'), false, loader)
            } catch (_: Throwable) {
                null
            }
        }
    }

    private fun Class<*>.holds(type: Class<*>): Boolean =
        declaredConstructors.any { c -> c.parameterTypes.any(type::isAssignableFrom) } || declaredFields.any { type.isAssignableFrom(it.type) }

    @Test
    fun noWidgetClassHoldsAnythingThatCanStartAQuestOrLike() {
        val classes = appClasses()
        assertTrue(classes.size >= 10, "the scan reaches the widget classes: ${classes.map { it.simpleName }}")
        for (forbidden in listOf(pl.hejtownik.core.repo.QuestRepository::class.java, pl.hejtownik.android.interact.PostInteractions::class.java, QuestsViewModel::class.java, pl.hejtownik.core.repo.PostRepository::class.java)) {
            assertEquals(emptyList(), classes.filter { it.holds(forbidden) }.map { it.name }, "no widget class holds ${forbidden.simpleName}")
        }
        assertTrue(QuestWidgetRunner::class.java.declaredConstructors.any { c -> c.parameterTypes.any { it == pl.hejtownik.core.repo.QuestReader::class.java } }, "the runner reads through the read-only type")
    }
}
