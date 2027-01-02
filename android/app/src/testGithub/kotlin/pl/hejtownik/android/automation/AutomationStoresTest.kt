package pl.hejtownik.android.automation

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.hejtownik.core.automation.AutomationKind
import pl.hejtownik.core.automation.AutomationState
import pl.hejtownik.core.automation.QuietHours
import pl.hejtownik.core.automation.PendingAction
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class AutomationStoresTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences(AutomationPrefsStore.FILE, Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences(SharedPrefsAutomationStateStore.FILE, Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun aFreshInstallHasEverythingOff() {
        assertEquals(AutomationPrefs(), AutomationPrefsStore.of(context).state.value)
        assertFalse(AutomationPrefs().settings(eliteUnlocked = true).enabled)
    }

    @Test
    fun quietHoursAreOnAndTheRehearsalIsOffByDefaultAndBothReachTheEngine() {
        val prefs = AutomationPrefs(enabled = true, consented = true)
        assertTrue(prefs.quiet)
        assertFalse(prefs.dryRun)
        assertEquals(QuietHours.DEFAULT, prefs.settings(true).quietHours)
        assertEquals(QuietHours.OFF, prefs.copy(quiet = false).settings(true).quietHours)
        assertTrue(prefs.copy(dryRun = true).settings(true).dryRun)
    }

    @Test
    fun theNewChoicesSurviveARestart() {
        AutomationPrefsStore.of(context).update { it.copy(dryRun = true, quiet = false) }
        val again = AutomationPrefsStore.of(context).state.value
        assertTrue(again.dryRun)
        assertFalse(again.quiet)
    }

    @Test
    fun theEngineSeesItOnlyWhenOnConsentedAndTheEliteOptionsAreUnlocked() {
        val on = AutomationPrefs(enabled = true, consented = true)
        assertTrue(on.settings(true).enabled)
        assertFalse(on.settings(false).enabled, "locked elite options")
        assertFalse(on.copy(consented = false).settings(true).enabled, "no confirmation")
        assertFalse(on.copy(enabled = false).settings(true).enabled)
    }

    @Test
    fun theChoicesSurviveARestart() {
        AutomationPrefsStore.of(context).update { it.copy(enabled = true, consented = true, piorun = true, comments = listOf("a", "b")) }
        val again = AutomationPrefsStore.of(context).state.value
        assertEquals(AutomationPrefs(enabled = true, piorun = true, comments = listOf("a", "b"), consented = true), again)
    }

    @Test
    fun theStateRoundTripsThroughItsFileAndTheJournalIsThere() = runTest {
        val store = SharedPrefsAutomationStateStore.of(context)
        val at = Instant.fromEpochMilliseconds(1_790_751_775_000L)
        val state = AutomationState(account = "ola", actions = listOf(at), pending = PendingAction(AutomationKind.Piorun, "p1", at))
        store.save(state)
        assertEquals(state, SharedPrefsAutomationStateStore.of(context).load())
        assertEquals(state, store.state.value)
    }

    @Test
    fun aDamagedStateIsMarkedDamagedSoTheEngineLocks() = runTest {
        context.getSharedPreferences(SharedPrefsAutomationStateStore.FILE, Context.MODE_PRIVATE).edit().putString("state", "{broken").commit()
        assertEquals(AutomationState(damaged = true), SharedPrefsAutomationStateStore.of(context).load())
    }

    @Test
    fun aWriteThatDidNotReachTheDiskIsAnErrorSoNothingIsSentOnTheStrengthOfIt() = runTest {
        val real = context.getSharedPreferences(SharedPrefsAutomationStateStore.FILE, Context.MODE_PRIVATE)
        val refusing = object : android.content.SharedPreferences by real {
            override fun edit(): android.content.SharedPreferences.Editor = object : android.content.SharedPreferences.Editor by real.edit() {
                override fun putString(key: String?, value: String?) = this
                override fun commit(): Boolean = false
            }
        }
        val store = SharedPrefsAutomationStateStore(refusing)
        assertFailsWith<java.io.IOException> { store.save(AutomationState(account = "ola")) }
        assertEquals(AutomationState(), store.state.value, "the screens are not told it was saved")
    }
}
