package pl.hejtownik.android.ui.settings

import android.app.Application
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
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
import pl.hejtownik.android.settings.AccountPanel
import pl.hejtownik.android.settings.AppVersion
import pl.hejtownik.android.settings.EliteSettings
import pl.hejtownik.android.settings.LocalSettings
import pl.hejtownik.android.settings.MessagingPanel
import pl.hejtownik.android.settings.SettingsUiState
import pl.hejtownik.core.model.AccountSettings
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class SettingsFoldTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose: ComposeContentTestRule get() = rules.compose

    private val version = AppVersion(name = "0.1.0", code = 1)

    private val member = SettingsUiState(
        local = LocalSettings(elite = EliteSettings(unlocked = true)),
        accountName = "kasia",
        account = AccountPanel.Ready(AccountSettings()),
        messaging = MessagingPanel(bubblesAvailable = true),
    )

    private val guest = SettingsUiState()

    private fun showContent(state: SettingsUiState) = compose.setContent {
        KoinApplication(application = { modules(module { single { ViewerStore() } }) }) {
            HejtownikTheme(dynamicColor = false) { SettingsContent(state = state, version = version, actions = SettingsActions()) }
        }
    }

    private fun scrollToHeading(title: String) {
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(title) and hasClickAction())
    }

    private fun titlesOf(state: SettingsUiState): List<String> {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<Application>()
        return settingsGroups(SettingsGroupScope(state, version, SettingsActions())).map { context.getString(it.titleRes) }
    }

    private fun foldOrUnfold(title: String) {
        compose.onNode(hasText(title) and hasClickAction()).performClick()
    }

    @Test
    fun everyGroupOfAMemberHasAHeadingThatIsAFoldButtonAtLeast48DpTall() {
        showContent(member)
        val titles = titlesOf(member)
        assertEquals(11, titles.size, "all the groups of a member with the elite options are drawn: $titles")
        for (title in titles) {
            scrollToHeading(title)
            val heading = compose.onNode(hasText(title) and hasClickAction())
            heading.assertHeightIsAtLeast(48.dp)
            heading.assertExists()
            compose.onNode(hasText(title) and hasClickAction() and (groupIsOpen or groupIsFolded)).assertExists()
        }
        compose.onAllNodesWithContentDescription("Zwiń", useUnmergedTree = true).assertCountEquals(0)
        compose.onAllNodesWithContentDescription("Rozwiń", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun everyGroupOfAGuestHasTheSameFoldingHeading() {
        showContent(guest)
        for (title in titlesOf(guest)) {
            scrollToHeading(title)
            compose.onNode(hasText(title) and hasClickAction() and (groupIsOpen or groupIsFolded)).assertExists()
        }
    }

    @Test
    fun theGroupsOfTheAccountAndTheLookStartOpenAndTheAboutAndPrivacyGroupsStartFolded() {
        val groups = settingsGroups(SettingsGroupScope(member, version, SettingsActions())).associate { it.id to it.openByDefault }
        for (id in listOf("appearance", "behaviour", "content", "notifications", "messages", "tinder", "account", "elite")) assertEquals(true, groups[id], id)
        for (id in listOf("about", "privacy")) assertEquals(false, groups[id], id)
    }

    @Test
    fun foldingTheAppearanceGroupHidesItsRowsAndUnfoldingBringsThemBack() {
        showContent(guest)
        compose.onNodeWithText("Czarne tło (AMOLED)").assertExists()
        foldOrUnfold("Wygląd")
        compose.onNodeWithText("Czarne tło (AMOLED)").assertDoesNotExist()
        compose.onNode(hasText("Wygląd") and groupIsFolded).assertExists()
        foldOrUnfold("Wygląd")
        compose.onNodeWithText("Czarne tło (AMOLED)").assertExists()
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun aFoldedGroupStaysFoldedAfterARotation() {
        val tester = StateRestorationTester(compose)
        tester.setContent {
            KoinApplication(application = { modules(module { single { ViewerStore() } }) }) {
                HejtownikTheme(dynamicColor = false) { SettingsContent(state = guest, version = version, actions = SettingsActions()) }
            }
        }
        foldOrUnfold("Wygląd")
        compose.onNodeWithText("Czarne tło (AMOLED)").assertDoesNotExist()
        tester.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("Czarne tło (AMOLED)").assertDoesNotExist()
        compose.onNode(hasText("Wygląd") and groupIsFolded).assertExists()
    }
}

private val groupIsOpen = androidx.compose.ui.test.SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription, "Rozwinięte")
private val groupIsFolded = androidx.compose.ui.test.SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription, "Zwinięte")
