package pl.hejtownik.android.tinder

import android.app.Application
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.android.detail.loggedInSession
import pl.hejtownik.android.interact.InteractionRunner
import pl.hejtownik.android.interact.SnackbarController
import pl.hejtownik.android.settings.AppVersion
import pl.hejtownik.android.settings.EliteSettings
import pl.hejtownik.android.settings.FakeAccountSettingsRepository
import pl.hejtownik.android.settings.InMemoryLocalSettings
import pl.hejtownik.android.settings.LocalSettings
import pl.hejtownik.android.settings.SettingsUiState
import pl.hejtownik.android.settings.SettingsViewModel
import pl.hejtownik.android.ui.settings.SettingsActions
import pl.hejtownik.android.ui.settings.tinderSwitchInPrivacy
import pl.hejtownik.android.ui.settings.SettingsContent
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class TinderSettingTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose: ComposeContentTestRule get() = rules.compose

    private fun show(enabled: Boolean, unlocked: Boolean = true, actions: SettingsActions = SettingsActions()) = compose.setContent {
        HejtownikTheme(dynamicColor = false) {
            SettingsContent(
                state = SettingsUiState(local = LocalSettings(hejtoTinder = enabled, elite = EliteSettings(unlocked = unlocked))),
                version = AppVersion(name = "0.1.0", code = 1),
                actions = actions,
            )
        }
    }

    @Test
    fun theSwitchIsOffByDefault() {
        assertFalse(LocalSettings().hejtoTinder)
    }

    @Test
    fun theSwitchIsAmongTheEliteOptionsAndSaysItIsAJoke() {
        show(enabled = false)
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Hejto Tinder"))
        compose.onNodeWithText("Hejto Tinder").assertExists()
        compose.onNodeWithText("Hejto Tinder").assertIsOff()
    }

    @Test
    fun theSwitchShowsTheStateAndTapsReportTheNewValue() {
        val seen = mutableListOf<Boolean>()
        show(enabled = true, actions = SettingsActions(onHejtoTinder = { seen += it }))
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Hejto Tinder"))
        compose.onNodeWithText("Hejto Tinder").assertIsOn()
        compose.onNodeWithText("Hejto Tinder", useUnmergedTree = true).performClick()
        assertEquals(listOf(false), seen)
    }

    @Test
    fun lockedButOnTheSwitchIsStillInPrivacyAndTurnsItOff() {
        val seen = mutableListOf<Boolean>()
        show(enabled = true, unlocked = false, actions = SettingsActions(onHejtoTinder = { seen += it }))
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Hejto Tinder"))
        compose.onNodeWithText("Hejto Tinder").assertIsOn()
        compose.onNodeWithText("Hejto Tinder", useUnmergedTree = true).performClick()
        assertEquals(listOf(false), seen)
    }

    @Test
    fun unlockedAndOnTheSwitchIsDrawnOnceNotTwice() {
        show(enabled = true, unlocked = true)
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Hejto Tinder"))
        compose.onAllNodesWithText("Hejto Tinder").assertCountEquals(1)
    }

    @Test
    fun whileTheOptionsAreLockedTheSwitchIsNotThere() {
        show(enabled = false, unlocked = false)
        compose.onNodeWithText("Hejto Tinder").assertDoesNotExist()
    }

    private val dispatcher = StandardTestDispatcher()

    @Test
    fun lockingTheEliteOptionsKeepsTheDeckOnAndTheEntryReachableForTurningItOff() = runTest(dispatcher) {
        Dispatchers.setMain(dispatcher)
        val appScope = CoroutineScope(dispatcher + SupervisorJob())
        try {
            val local = InMemoryLocalSettings(LocalSettings(hejtoTinder = true, elite = EliteSettings(unlocked = true)))
            val store = MemoryTinderStore(TinderState(account = "kasia").withSwipe("anna", SwipeDecision.Match))
            val vm = SettingsViewModel(
                accountSettings = FakeAccountSettingsRepository(),
                sessionManager = loggedInSession(dispatcher),
                local = local,
                viewer = ViewerStore(),
                runner = InteractionRunner({ true }, appScope, SnackbarController()),
                forgetTinder = store::clear,
            )
            vm.lockElite()
            advanceUntilIdle()
            assertTrue(local.settings.value.hejtoTinder, "locking never turns the deck off")
            assertTrue(tinderInDrawer(enabled = local.settings.value.hejtoTinder, loggedIn = true), "the entry stays")
            assertTrue(local.settings.value.tinderSwitchInPrivacy(), "and its switch is in the visible group")
            vm.setHejtoTinder(false)
            advanceUntilIdle()
            assertEquals(TinderState(), store.state.value)
            assertFalse(tinderInDrawer(enabled = local.settings.value.hejtoTinder, loggedIn = true))
            assertFalse(local.settings.value.tinderSwitchInPrivacy())
        } finally {
            appScope.cancel()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun turningItOffForgetsWhatTheDeckKeptAndTurningItOnKeepsNothingNew() = runTest(dispatcher) {
        Dispatchers.setMain(dispatcher)
        val appScope = CoroutineScope(dispatcher + SupervisorJob())
        try {
            val local = InMemoryLocalSettings()
            val store = MemoryTinderStore(TinderState(account = "kasia").withSwipe("anna", SwipeDecision.Match))
            val session = loggedInSession(dispatcher)
            val vm = SettingsViewModel(
                accountSettings = FakeAccountSettingsRepository(),
                sessionManager = session,
                local = local,
                viewer = ViewerStore(),
                runner = InteractionRunner({ true }, appScope, SnackbarController()),
                forgetTinder = store::clear,
            )
            vm.setHejtoTinder(true)
            advanceUntilIdle()
            assertTrue(local.settings.value.hejtoTinder)
            assertEquals(listOf("anna"), store.state.value.matches, "switching on wipes nothing")
            vm.setHejtoTinder(false)
            advanceUntilIdle()
            assertFalse(local.settings.value.hejtoTinder)
            assertEquals(TinderState(), store.state.value)
        } finally {
            appScope.cancel()
            Dispatchers.resetMain()
        }
    }
}
