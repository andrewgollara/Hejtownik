package pl.hejtownik.android.quests

import pl.hejtownik.android.stripKotlinComments
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class QuestGuardTest {

    private val appDir = File(checkNotNull(System.getProperty("user.dir"))).also {
        check(File(it, "build.gradle.kts").exists()) { "expected working dir android/app, got $it" }
    }

    private fun kotlinSources(dir: File): List<File> = dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

    private val mainSources: List<File>
        get() = kotlinSources(File(appDir, "src/main")) + kotlinSources(File(appDir.parentFile, "designsystem/src/main"))

    private val questSources: List<File>
        get() = mainSources.filter {
            val path = it.invariantSeparatorsPath
            "/pl/hejtownik/android/quests/" in path || "/pl/hejtownik/android/ui/quests/" in path
        }

    private fun code(file: File) = stripKotlinComments(file.readText())

    @Test
    fun theScanReachesTheQuestSources() {
        val names = questSources.map { it.name }
        for (expected in listOf("QuestsViewModel.kt", "GivePiorunyViewModel.kt", "QuestsScreen.kt", "GivePiorunyScreen.kt", "QuestHints.kt")) {
            assertTrue(expected in names, "the scan must reach $expected, found $names")
        }
    }

    @Test
    fun aQuestIsStartedInOnePlaceOnlyAndOnlyAfterTheConfirmation() {
        val callers = mainSources.filter { Regex("""\b(repository|quests|questRepository|questsRepository)\.start\(\)""").containsMatchIn(code(it)) }.map { it.name }
        assertEquals(listOf("QuestsViewModel.kt"), callers, "the repository's start is called from QuestsViewModel only")
        val source = code(questSources.single { it.name == "QuestsViewModel.kt" })
        val confirm = source.substringAfter("fun confirmStart(").substringBefore("companion object")
        assertTrue("repository.start()" in confirm, "the one call sits in confirmStart")
        assertEquals(1, Regex("""repository\.start\(\)""").findAll(source).count())
        assertTrue("if (!state.askingToStart || state.starting) return" in confirm, "nothing is sent unless the confirmation is open and no start is in flight")
        val asking = source.substringAfter("fun askToStart(").substringBefore("fun dismissStart(")
        assertFalse("start()" in asking, "asking never starts")
    }

    @Test
    fun noLikeIsGivenFromTheQuestCodeExceptByTheTapOnACard() {
        val direct = Regex("""\.(like|likeComment|unlike)\(""")
        for (file in questSources) assertFalse(direct.containsMatchIn(code(file)), "${file.name}: a like goes through the shared interaction layer, on a tap")
        val give = code(questSources.single { it.name == "GivePiorunyViewModel.kt" })
        assertEquals(1, Regex("""list\.toggleLike\(""").findAll(give).count(), "one place gives a like")
        val toggle = give.substringAfter("fun toggleLike(").substringBefore("/** Reads the quest at once")
        assertTrue("list.toggleLike(slug, wantsLiked, onRequireLogin)" in toggle, "and it is the tap's own function")
    }

    @Test
    fun theQuestViewModelsHaveNoLoopNoTimerAndNoAutomaticStep() {
        val automatic = Regex("""\bwhile\s*\(|\brepeat\s*\(|\bforEach\b|\bfor\s*\(|\bTimer\b|scheduleAtFixedRate|\bAlarmManager\b|\bWorkManager\b|\bCoroutineWorker\b|\bPeriodicWork""")
        for (name in listOf("QuestsViewModel.kt", "GivePiorunyViewModel.kt")) {
            val hit = automatic.find(code(questSources.single { it.name == name }))
            assertTrue(hit == null, "$name: no loop, timer or work that could act by itself (${hit?.value})")
        }
    }

    @Test
    fun theOnlyLoopOfTheScreensTicksTheClockAndAsksNothing() {
        val screen = code(questSources.single { it.name == "QuestsScreen.kt" })
        val loop = screen.substringAfter("while (true) {").substringBefore("}")
        assertTrue("viewModel.tick()" in loop && "delay(" in loop)
        assertFalse(Regex("""start|confirm|ask|like""", RegexOption.IGNORE_CASE).containsMatchIn(loop), "the tick loop does nothing but move the clock")
    }

    @Test
    fun theQuestCodeLogsNothingAndKnowsNoCredentials() {
        val output = Regex("""\bLog\.\w+\(|\bprintln\(|\bprint\(|\bTimber\b|\blogger\b|printStackTrace""")
        val secrets = Regex("""(?i)\bpassword\b|\bCredentials\b|\baccessToken\b|\bbearer\b|\bAuthorization\b""")
        for (file in questSources) {
            assertTrue(output.find(code(file)) == null, "${file.name}: no logging")
            assertTrue(secrets.find(code(file)) == null, "${file.name}: no credentials")
        }
    }

    @Test
    fun theCoreRepositoryOnlyReadsAndStartsWithNoBody() {
        val core = File(appDir.parentFile.parentFile, "core/src/commonMain/kotlin/pl/hejtownik/core/repo/QuestRepository.kt")
        val source = stripKotlinComments(core.readText())
        assertTrue("HttpMethod.Post, PATH, authMode = AuthMode.Required" in source, "the start is a bodyless POST")
        assertFalse("jsonBody" in source, "no body is ever sent")
        assertEquals(setOf("list", "start"), Regex("""suspend fun (\w+)\(""").findAll(source.substringAfter("interface QuestRepository").substringBefore("internal class")).map { it.groupValues[1] }.toSet())
    }

    @Test
    fun theReminderCodeOnlyReadsAndNeverStartsOrLikes() {
        val reminder = questSources.filter { "/quests/reminder/" in it.invariantSeparatorsPath }
        assertTrue(reminder.size >= 4, "the scan reaches the reminder sources: ${reminder.map { it.name }}")
        val forbidden = Regex("""\.start\(\)|\.like\(|\.unlike\(|toggleLike|likeComment|PostInteractions|QuestsViewModel|InteractionRunner""")
        val adapter = File(appDir, "src/main/kotlin/pl/hejtownik/android/messages/notify/QuestNotificationAdapter.kt")
        for (file in reminder + adapter) assertTrue(forbidden.find(code(file)) == null, "${file.name}: reminders only read the list and notify")
        val runner = code(reminder.single { it.name == "QuestReminderRunner.kt" })
        assertTrue("quests.list(" in runner && "refreshOn401 = false" in runner, "the one request is the list, never refreshing the session")
        assertEquals(1, Regex("""\bquests\.\w+\(""").findAll(runner).count(), "the runner calls the repository once, to read")
        val adapterCode = code(adapter)
        assertFalse("addAction" in adapterCode, "a reminder has no action button")
    }

    @Test
    fun theReminderStateFileIsOutOfEveryBackup() {
        for (name in listOf("backup_rules.xml", "data_extraction_rules.xml")) {
            val xml = File(appDir, "src/main/res/xml/$name").readText()
            assertTrue("datastore/hejtownik_quest_reminders.preferences_pb\"" in xml, "$name excludes the reminder state")
            assertTrue("datastore/hejtownik_quest_reminders.preferences_pb.tmp\"" in xml, "$name excludes the reminder state's temp file")
        }
    }

    @Test
    fun theReminderIsOffByDefaultAndNeedsTheEliteOptionsToo() {
        val settings = pl.hejtownik.android.settings.EliteSettings()
        assertFalse(settings.questReminders)
        assertFalse(settings.copy(questReminders = true).questRemindersActive, "locked elite options switch it off")
        assertTrue(settings.copy(unlocked = true, questReminders = true).questRemindersActive)
        assertFalse(settings.copy(unlocked = true).questRemindersActive)
    }



    private fun appClasses(): List<Class<*>> {
        val location = File(QuestsViewModel::class.java.protectionDomain.codeSource.location.toURI())
        val loader = QuestsViewModel::class.java.classLoader
        val names = if (location.isDirectory) {
            location.walkTopDown().filter { it.isFile && it.extension == "class" }.map { it.relativeTo(location).invariantSeparatorsPath }.toList()
        } else {
            java.util.zip.ZipFile(location).use { zip -> zip.entries().asSequence().map { it.name }.filter { it.endsWith(".class") }.toList() }
        }
        return names.mapNotNull { entry ->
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
    fun theReadOnlyTypeCannotStartAndOnlyTheFullRepositoryCan() {
        fun Class<*>.own() = declaredMethods.filter { !it.isSynthetic && !java.lang.reflect.Modifier.isStatic(it.modifiers) }.map { it.name }.toSet()
        assertEquals(setOf("list"), pl.hejtownik.core.repo.QuestReader::class.java.own())
        assertEquals(setOf("start"), pl.hejtownik.core.repo.QuestRepository::class.java.own())
        assertTrue(pl.hejtownik.core.repo.QuestReader::class.java.isAssignableFrom(pl.hejtownik.core.repo.QuestRepository::class.java))
    }

    @Test
    fun onlyQuestsViewModelHoldsSomethingThatCanStartAQuest() {
        val classes = appClasses()
        assertTrue(classes.size > 500 && classes.any { it == QuestsViewModel::class.java }, "the scan reaches the app's classes (${classes.size})")
        val holders = classes.filter { it.holds(pl.hejtownik.core.repo.QuestRepository::class.java) }.map { it.name.substringBefore('$') }.toSet()
        assertEquals(setOf(QuestsViewModel::class.java.name), holders, "nothing but the Wyzwania screen's view model is handed the start call (the reminders and the give helper get a QuestReader)")
    }

    @Test
    fun theReminderAndGiveClassesAreHandedOnlyTheReadingHalf() {
        val read = pl.hejtownik.core.repo.QuestReader::class.java
        for (type in listOf(pl.hejtownik.android.quests.reminder.QuestReminderRunner::class.java, GivePiorunyViewModel::class.java)) {
            assertTrue(type.declaredConstructors.any { c -> c.parameterTypes.any { it == read } }, "${type.simpleName} reads the list through the read-only type")
        }
    }

    @Test
    fun noReminderClassHoldsAnInteractionLayerOrTheQuestsViewModel() {
        val reminderClasses = appClasses().filter { it.name.startsWith("pl.hejtownik.android.quests.reminder.") || it.name.startsWith("pl.hejtownik.android.messages.notify.QuestNotificationAdapter") }
        assertTrue(reminderClasses.size >= 8, "the scan reaches the reminder classes: ${reminderClasses.map { it.simpleName }}")
        for (forbidden in listOf(pl.hejtownik.android.interact.PostInteractions::class.java, QuestsViewModel::class.java, pl.hejtownik.core.repo.PostRepository::class.java)) {
            val offenders = reminderClasses.filter { it.holds(forbidden) }.map { it.name }
            assertEquals(emptyList(), offenders, "no reminder class holds ${forbidden.simpleName}")
        }
    }

    @Test
    fun theGiveViewModelGivesALikeOnlyThroughTheSharedLayerAndNeverUnlikesOnItsOwn() {
        val methods = GivePiorunyViewModel::class.java.declaredMethods.map { it.name }.toSet()
        assertTrue(methods.none { "unlike" in it.lowercase() || "likeall" in it.lowercase() || "giveall" in it.lowercase() }, "no un-like, no like-all: $methods")
    }
}
