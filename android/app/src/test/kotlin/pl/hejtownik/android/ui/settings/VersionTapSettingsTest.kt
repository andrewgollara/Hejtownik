package pl.hejtownik.android.ui.settings

import android.app.Application
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.semantics.SemanticsProperties
import org.robolectric.shadows.ShadowToast
import pl.hejtownik.android.settings.EliteSettings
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
import pl.hejtownik.android.R
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.android.settings.AboutViewModel
import pl.hejtownik.android.settings.AccountPanel
import pl.hejtownik.android.settings.AppVersion
import pl.hejtownik.android.settings.InMemoryLocalSettings
import pl.hejtownik.android.settings.MessagingPanel
import pl.hejtownik.android.settings.SettingsUiState
import pl.hejtownik.core.model.AccountSettings
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class VersionTapSettingsTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose: ComposeContentTestRule get() = rules.compose

    private val store = InMemoryLocalSettings()
    private val viewModel = AboutViewModel(local = store, nowMillis = { compose.mainClock.currentTime })
    private val version = AppVersion(name = "0.1.0", code = 1)

    private val guest = SettingsUiState()
    private val member = SettingsUiState(
        accountName = "kasia",
        account = AccountPanel.Ready(AccountSettings()),
        messaging = MessagingPanel(bubblesAvailable = true),
    )

    private fun showSettings(base: SettingsUiState) = compose.setContent {
        KoinApplication(application = { modules(module { single { ViewerStore() } }) }) {
            HejtownikTheme(dynamicColor = false) {
                VersionTapHost(viewModel = viewModel, unlockedMessage = R.string.settings_elite_unlocked) { onVersionTap ->
                    val local by store.settings.collectAsState()
                    SettingsContent(state = base.copy(local = local), version = version, actions = SettingsActions(onVersionTap = onVersionTap))
                }
            }
        }
    }

    private fun openAboutGroup() {
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("O aplikacji") and hasClickAction())
        compose.onNode(hasText("O aplikacji") and hasClickAction()).performClick()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Wersja"))
    }

    private fun tapVersionRow(times: Int, gapMillis: Long) {
        repeat(times) {
            compose.onNodeWithText("Wersja", useUnmergedTree = true).performClick()
            compose.mainClock.advanceTimeBy(gapMillis)
        }
    }

    private fun scrolled(): Float =
        compose.onNode(hasScrollAction()).fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()

    private fun assertTheListCameToTheEliteGroup(scrolledBefore: Float) {
        assertTrue(scrolled() > scrolledBefore, "the list did not scroll to the new group")
        compose.onNodeWithText("Opcje elitarne").assertIsDisplayed()
        compose.onNodeWithText("Biblioteka lore").assertIsDisplayed()
    }

    @Test
    fun theVersionRowShowsTheVersionAndTheEliteGroupIsNotThereAtFirst() {
        showSettings(guest)
        openAboutGroup()
        compose.onNodeWithText("0.1.0 (1)").assertIsDisplayed()
        compose.onNodeWithText("Opcje elitarne").assertDoesNotExist()
    }

    @Test
    fun sevenQuickTapsAsAMemberOpenTheEliteGroupWithTheLoreLibrary() {
        showSettings(member)
        openAboutGroup()
        val before = scrolled()
        tapVersionRow(times = 7, gapMillis = 300)
        assertTrue(store.settings.value.elite.unlocked)
        assertTheListCameToTheEliteGroup(before)
    }

    @Test
    fun sevenQuickTapsAsAGuestOpenTheEliteGroupWithTheLoreLibrary() {
        showSettings(guest)
        openAboutGroup()
        val before = scrolled()
        tapVersionRow(times = 7, gapMillis = 300)
        assertTrue(store.settings.value.elite.unlocked)
        assertTheListCameToTheEliteGroup(before)
    }

    @Test
    fun theSettingsScreenSaysWhereTheEliteGroupIs() {
        showSettings(member)
        openAboutGroup()
        tapVersionRow(times = 7, gapMillis = 300)
        assertEquals("Opcje elitarne odblokowane. Są na dole listy.", ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun optionsThatWereAlreadyUnlockedAreNotScrolledToWhenTheScreenOpens() {
        store.update { it.copy(elite = EliteSettings(unlocked = true)) }
        showSettings(member)
        assertEquals(0f, scrolled())
    }

    @Test
    fun theTapsCountThroughASearchResultAndTheSearchStaysAsItIs() {
        showSettings(member)
        compose.onNodeWithText("Szukaj w ustawieniach").performTextInput("wersja")
        compose.onNodeWithText("Wersja i informacje", useUnmergedTree = true).assertIsDisplayed()
        tapVersionRow(times = 7, gapMillis = 300)
        assertTrue(store.settings.value.elite.unlocked)
        compose.onNodeWithText("wersja").assertIsDisplayed()
        compose.onNodeWithText("Wersja i informacje", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun sixQuickTapsDoNothing() {
        showSettings(member)
        openAboutGroup()
        tapVersionRow(times = 6, gapMillis = 300)
        assertFalse(store.settings.value.elite.unlocked)
        compose.onNodeWithText("Opcje elitarne").assertDoesNotExist()
    }

    @Test
    fun sevenSlowTapsDoNothing() {
        showSettings(member)
        openAboutGroup()
        tapVersionRow(times = 7, gapMillis = 3_500)
        assertFalse(store.settings.value.elite.unlocked)
        compose.onNodeWithText("Opcje elitarne").assertDoesNotExist()
    }

    @Test
    fun theVersionRowDoesNotLeaveTheScreenAndTheInformationRowStillOpensTheAboutScreen() {
        var opened = 0
        compose.setContent {
            KoinApplication(application = { modules(module { single { ViewerStore() } }) }) {
                HejtownikTheme(dynamicColor = false) {
                    VersionTapHost(viewModel = viewModel) { onVersionTap ->
                        SettingsContent(state = guest, version = version, actions = SettingsActions(onVersionTap = onVersionTap, onOpenAbout = { opened++ }))
                    }
                }
            }
        }
        openAboutGroup()
        tapVersionRow(times = 2, gapMillis = 300)
        assertEquals(0, opened)
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Wersja i informacje"))
        compose.onNodeWithText("Wersja i informacje", useUnmergedTree = true).performClick()
        assertEquals(1, opened)
    }

    private fun showAbout() = compose.setContent {
        HejtownikTheme(dynamicColor = false) {
            VersionTapHost(viewModel = viewModel) { onVersionTap ->
                AboutContent(
                    version = version,
                    onOpenLicences = {},
                    onOpenPrivacyPolicy = {},
                    onOpenSourceCode = {},
                    onOpenHejto = {},
                    onVersionTap = onVersionTap,
                )
            }
        }
    }

    private fun tapAboutVersion(times: Int) = repeat(times) {
        compose.onNodeWithText("Wersja 0.1.0 (1)").performClick()
        compose.mainClock.advanceTimeBy(300)
    }

    @Test
    fun theCountdownToastStartsAtTheThirdTapAndTheLastTapsConfirm() {
        showAbout()
        tapAboutVersion(2)
        assertEquals(null, ShadowToast.getTextOfLatestToast())
        tapAboutVersion(1)
        assertEquals("Jeszcze 4 kliknięcia…", ShadowToast.getTextOfLatestToast())
        tapAboutVersion(3)
        assertEquals("Jeszcze 1 kliknięcie…", ShadowToast.getTextOfLatestToast())
        tapAboutVersion(1)
        assertEquals("Opcje elitarne odblokowane. Znajdziesz je w ustawieniach.", ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun sevenMoreTapsAfterTheUnlockSayTheOptionsAreAlreadyOpen() {
        showAbout()
        tapAboutVersion(7)
        assertTrue(store.settings.value.elite.unlocked)
        tapAboutVersion(7)
        assertEquals("Opcje elitarne są już odblokowane.", ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun sevenQuickTapsOnTheVersionOfTheAboutScreenOpenTheEliteOptions() {
        compose.setContent {
            HejtownikTheme(dynamicColor = false) {
                VersionTapHost(viewModel = viewModel) { onVersionTap ->
                    AboutContent(
                        version = version,
                        onOpenLicences = {},
                        onOpenPrivacyPolicy = {},
                        onOpenSourceCode = {},
                        onOpenHejto = {},
                        onVersionTap = onVersionTap,
                    )
                }
            }
        }
        repeat(6) {
            compose.onNodeWithText("Wersja 0.1.0 (1)").performClick()
            compose.mainClock.advanceTimeBy(300)
        }
        assertFalse(store.settings.value.elite.unlocked)
        compose.onNodeWithText("Wersja 0.1.0 (1)").performClick()
        assertTrue(store.settings.value.elite.unlocked)
    }
}
