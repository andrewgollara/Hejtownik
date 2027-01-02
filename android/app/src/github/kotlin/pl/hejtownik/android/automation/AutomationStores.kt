package pl.hejtownik.android.automation

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.withContext
import pl.hejtownik.core.automation.AutomationComments
import pl.hejtownik.core.automation.AutomationSettings
import pl.hejtownik.core.automation.AutomationState
import pl.hejtownik.core.automation.AutomationStateCodec
import pl.hejtownik.core.automation.QuestAutomationStore
import pl.hejtownik.core.automation.QuietHours

data class AutomationPrefs(
    val enabled: Boolean = false,
    val piorun: Boolean = false,
    val start: Boolean = false,
    val comment: Boolean = false,
    val comments: List<String> = emptyList(),
    val consented: Boolean = false,
    val dryRun: Boolean = false,
    val quiet: Boolean = true,
) {
    fun settings(eliteUnlocked: Boolean): AutomationSettings = AutomationSettings(
        enabled = enabled && consented && eliteUnlocked,
        piorun = piorun,
        start = start,
        comment = comment,
        comments = comments,
        dryRun = dryRun,
        quietHours = if (quiet) QuietHours.DEFAULT else QuietHours.OFF,
    )
}

class AutomationPrefsStore(private val prefs: SharedPreferences) {
    private val flow = MutableStateFlow(read())
    val state: StateFlow<AutomationPrefs> = flow.asStateFlow()

    fun update(transform: (AutomationPrefs) -> AutomationPrefs) {
        val next = flow.updateAndGet(transform)
        prefs.edit()
            .putBoolean(ENABLED, next.enabled)
            .putBoolean(PIORUN, next.piorun)
            .putBoolean(START, next.start)
            .putBoolean(COMMENT, next.comment)
            .putBoolean(CONSENTED, next.consented)
            .putBoolean(DRY_RUN, next.dryRun)
            .putBoolean(QUIET, next.quiet)
            .putString(COMMENTS, AutomationComments.toText(next.comments))
            .commit()
    }

    private fun read(): AutomationPrefs = try {
        AutomationPrefs(
            enabled = prefs.getBoolean(ENABLED, false),
            piorun = prefs.getBoolean(PIORUN, false),
            start = prefs.getBoolean(START, false),
            comment = prefs.getBoolean(COMMENT, false),
            comments = AutomationComments.parse(prefs.getString(COMMENTS, "").orEmpty()),
            consented = prefs.getBoolean(CONSENTED, false),
            dryRun = prefs.getBoolean(DRY_RUN, false),
            quiet = prefs.getBoolean(QUIET, true),
        )
    } catch (_: ClassCastException) {

        AutomationPrefs()
    }

    companion object {
        const val FILE = "hejtownik_quest_automation"
        private const val ENABLED = "enabled"
        private const val PIORUN = "piorun"
        private const val START = "start"
        private const val COMMENT = "comment"
        private const val CONSENTED = "consented"
        private const val DRY_RUN = "dry_run"
        private const val QUIET = "quiet"
        private const val COMMENTS = "comments"

        fun of(context: Context): AutomationPrefsStore = AutomationPrefsStore(context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE))
    }
}

class SharedPrefsAutomationStateStore(private val prefs: SharedPreferences) : QuestAutomationStore {
    private val flow = MutableStateFlow(AutomationStateCodec.decode(readText()))
    val state: StateFlow<AutomationState> = flow.asStateFlow()

    override suspend fun load(): AutomationState = withContext(Dispatchers.IO) { AutomationStateCodec.decode(readText()) }

    override suspend fun save(state: AutomationState) {

        val saved = withContext(Dispatchers.IO) { prefs.edit().putString(KEY, AutomationStateCodec.encode(state)).commit() }
        if (!saved) throw java.io.IOException("the automation state could not be saved")
        flow.value = state
    }

    private fun readText(): String? = try {
        prefs.getString(KEY, null)
    } catch (_: ClassCastException) {
        null
    }

    companion object {
        const val FILE = "hejtownik_quest_automation_state"
        private const val KEY = "state"

        fun of(context: Context): SharedPrefsAutomationStateStore = SharedPrefsAutomationStateStore(context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE))
    }
}
