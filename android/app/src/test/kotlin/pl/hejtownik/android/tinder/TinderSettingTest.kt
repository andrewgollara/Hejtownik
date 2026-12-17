package pl.hejtownik.android.tinder

import android.app.Application
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.koin.compose.KoinApplication
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.android.detail.guestSession
import pl.hejtownik.android.detail.loggedInSession
import pl.hejtownik.android.interact.InteractionRunner
import pl.hejtownik.android.interact.SnackbarController
import pl.hejtownik.android.settings.AccountPanel
import pl.hejtownik.android.settings.AppVersion
import pl.hejtownik.android.settings.FakeAccountSettingsRepository
import pl.hejtownik.android.settings.InMemoryLocalSettings
import pl.hejtownik.android.settings.LocalSettings
import pl.hejtownik.android.settings.SettingsUiState
import pl.hejtownik.android.settings.SettingsViewModel
import pl.hejtownik.android.settings.TinderPanel
import pl.hejtownik.android.ui.settings.SettingsActions
import pl.hejtownik.android.ui.settings.SettingsContent
import pl.hejtownik.core.model.AccountSettings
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

    private fun member(enabled: Boolean) = SettingsUiState(
        accountName = "kasia",
        account = AccountPanel.Ready(AccountSettings()),
        tinder = TinderPanel(enabled),
    )

    private fun show(state: SettingsUiState, actions: SettingsActions = SettingsActions()) = compose.setContent {
        KoinApplication(application = { modules(module { single { ViewerStore() } }) }) {
            HejtownikTheme(dynamicColor = false) { SettingsContent(state = state, version = AppVersion(name = "0.1.0", code = 1), actions = actions) }
        }
    }

    private fun scrollTo(text: String) = compose.onNode(hasScrollAction()).performScrollToNode(hasText(text))

    @Test
    fun theDeckIsOffByDefaultAndTheMirrorFlagToo() {
        assertFalse(LocalSettings().hejtoTinder)
        assertFalse(SettingsUiState().tinder.enabled)
    }

    @Test
    fun aGuestHasNoTinderGroup() {
        show(SettingsUiState())
        compose.onAllNodesWithText("Hejto Tinder").assertCountEquals(0)
        compose.onAllNodesWithText("Włącz Hejto Tinder").assertCountEquals(0)
    }

    @Test
    fun aMemberSeesTheSwitchOffAndNoRowsOfAnOffDeck() {
        show(member(enabled = false))
        scrollTo("Włącz Hejto Tinder")
        compose.onNodeWithText("Włącz Hejto Tinder").assertIsOff()
        compose.onAllNodesWithText("Moje słowa").assertCountEquals(0)
        compose.onAllNodesWithText("Usuń dane Hejto Tindera").assertCountEquals(0)
    }

    @Test
    fun theGroupFoldsAndTheHeadingIsAtLeast48DpTall() {
        show(member(enabled = true))
        scrollTo("Hejto Tinder")
        compose.onNode(hasText("Hejto Tinder") and hasClickAction()).assertHeightIsAtLeast(48.dp)
        compose.onNodeWithText("Moje słowa").assertExists()
        compose.onNode(hasText("Hejto Tinder") and hasClickAction()).performClick()
        compose.onAllNodesWithText("Moje słowa").assertCountEquals(0)
        compose.onAllNodesWithText("Włącz Hejto Tinder").assertCountEquals(0)
    }

    @Test
    fun turningTheSwitchOnAsksFirstAndOnlyTheConfirmationEnables() {
        var enabled = 0
        show(member(enabled = false), SettingsActions(onTinderEnable = { enabled++ }))
        scrollTo("Włącz Hejto Tinder")
        compose.onNodeWithText("Włącz Hejto Tinder", useUnmergedTree = true).performClick()
        assertEquals(0, enabled, "the tap alone enables nothing")
        compose.onNodeWithText("Włączyć Hejto Tindera?").assertExists()
        compose.onNodeWithText("Anuluj").performClick()
        assertEquals(0, enabled)
        compose.onNodeWithText("Włączyć Hejto Tindera?").assertDoesNotExist()
        compose.onNodeWithText("Włącz Hejto Tinder", useUnmergedTree = true).performClick()
        compose.onNodeWithText("Włączam").performClick()
        assertEquals(1, enabled)
    }

    @Test
    fun theConsentSaysWhatIsReadAndThatNothingIsPublished() {
        show(member(enabled = false))
        scrollTo("Włącz Hejto Tinder")
        compose.onNodeWithText("Włącz Hejto Tinder", useUnmergedTree = true).performClick()
        compose.onNode(hasText("publiczne wpisy i komentarze", substring = true)).assertExists()
        compose.onNode(hasText("Nic nie publikuje", substring = true)).assertExists()
    }

    @Test
    fun turningTheSwitchOffDisablesAtOnce() {
        var disabled = 0
        show(member(enabled = true), SettingsActions(onTinderDisable = { disabled++ }))
        scrollTo("Włącz Hejto Tinder")
        compose.onNodeWithText("Włącz Hejto Tinder").assertIsOn()
        compose.onNodeWithText("Włącz Hejto Tinder", useUnmergedTree = true).performClick()
        assertEquals(1, disabled)
    }

    @Test
    fun myWordsOpensTheirScreenAndDeleteAsksFirst() {
        var words = 0
        var deleted = 0
        show(member(enabled = true), SettingsActions(onOpenTinderWords = { words++ }, onTinderDeleteData = { deleted++ }))
        scrollTo("Moje słowa")
        compose.onNodeWithText("Moje słowa").performClick()
        assertEquals(1, words)
        compose.onNodeWithText("Usuń dane Hejto Tindera").performClick()
        assertEquals(0, deleted)
        compose.onNodeWithText("Usunąć dane Hejto Tindera?").assertExists()
        compose.onNodeWithText("Usuń").performClick()
        assertEquals(1, deleted)
    }

    @Test
    fun theGroupIsFoundBySearchWordsTheTitleDoesNotHave() {
        compose.setContent {
            KoinApplication(application = { modules(module { single { ViewerStore() } }) }) {
                HejtownikTheme(dynamicColor = false) {
                    SettingsContent(state = member(enabled = true), version = AppVersion(name = "0.1.0", code = 1), actions = SettingsActions())
                }
            }
        }
        compose.onNode(androidx.compose.ui.test.hasSetTextAction()).performTextInput("dopasowania")
        compose.onNodeWithText("Włącz Hejto Tinder", useUnmergedTree = true).assertExists()
    }



    private val dispatcher = StandardTestDispatcher()

    private suspend fun viewModel(local: InMemoryLocalSettings, gate: TinderGate, appScope: CoroutineScope, guest: Boolean = false) = SettingsViewModel(
        accountSettings = FakeAccountSettingsRepository(),
        sessionManager = if (guest) guestSession(dispatcher) else loggedInSession(dispatcher),
        local = local,
        viewer = ViewerStore(),
        runner = InteractionRunner({ true }, appScope, SnackbarController()),
        tinder = gate,
    )

    private fun scoped(block: suspend kotlinx.coroutines.test.TestScope.(CoroutineScope) -> Unit) = runTest(dispatcher) {
        Dispatchers.setMain(dispatcher)
        val appScope = CoroutineScope(dispatcher + SupervisorJob())
        try {
            block(appScope)
        } finally {
            appScope.cancel()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun consentEnablesTheDeckAndTheStateFollows() = scoped { appScope ->
        val store = MemoryTinderStore()
        val local = InMemoryLocalSettings()
        val gate = TinderGate(store, MemoryWordCacheStore(), loggedInSession(dispatcher), local, appScope).also { it.start() }
        val vm = viewModel(local, gate, appScope)
        advanceUntilIdle()
        assertFalse(vm.state.value.tinder.enabled)
        vm.enableTinder()
        advanceUntilIdle()
        assertTrue(vm.state.value.tinder.enabled)
        assertEquals(TinderConsent.CURRENT_VERSION, store.state.value.consentVersion)
    }

    @Test
    fun disablingDeletesTheDataAndTheConsent() = scoped { appScope ->
        val store = MemoryTinderStore(onState.withSwipe("anna", SwipeDecision.Match))
        val words = filledWords()
        val local = InMemoryLocalSettings(LocalSettings(hejtoTinder = true))
        val gate = TinderGate(store, words, loggedInSession(dispatcher), local, appScope).also { it.start() }
        val vm = viewModel(local, gate, appScope)
        advanceUntilIdle()
        assertTrue(vm.state.value.tinder.enabled)
        vm.disableTinder()
        advanceUntilIdle()
        assertFalse(store.state.value.hasData)
        assertFalse(store.state.value.active)
        assertEquals(0, store.state.value.consentVersion)
        assertTrue(words.isEmpty())
        assertFalse(vm.state.value.tinder.enabled)
    }

    @Test
    fun deletingTheDataKeepsTheDeckOn() = scoped { appScope ->
        val store = MemoryTinderStore(onState.withSwipe("anna", SwipeDecision.Match))
        val words = filledWords()
        val local = InMemoryLocalSettings(LocalSettings(hejtoTinder = true))
        val gate = TinderGate(store, words, loggedInSession(dispatcher), local, appScope).also { it.start() }
        val vm = viewModel(local, gate, appScope)
        advanceUntilIdle()
        vm.deleteTinderData()
        advanceUntilIdle()
        assertFalse(store.state.value.hasData)
        assertTrue(store.state.value.active)
        assertTrue(words.isEmpty())
        assertTrue(vm.state.value.tinder.enabled)
    }

    @Test
    fun aGuestCannotEnableTheDeck() = scoped { appScope ->
        val store = MemoryTinderStore()
        val local = InMemoryLocalSettings()
        val gate = TinderGate(store, MemoryWordCacheStore(), guestSession(dispatcher), local, appScope).also { it.start() }
        val vm = viewModel(local, gate, appScope, guest = true)
        vm.enableTinder()
        advanceUntilIdle()
        assertFalse(vm.state.value.tinder.enabled)
        assertFalse(store.state.value.active)
    }
}
