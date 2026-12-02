package pl.hejtownik.android.ui

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.test.core.app.ApplicationProvider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performClick
import androidx.compose.ui.platform.testTag
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberNavBackStack
import org.junit.Rule
import org.junit.rules.RuleChain
import pl.hejtownik.android.ComposeTestRules
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.hejtownik.android.R
import pl.hejtownik.android.nav.DrawerCounts
import pl.hejtownik.android.nav.DrawerTarget
import pl.hejtownik.android.nav.MainBackStack
import pl.hejtownik.android.nav.MainDestination
import pl.hejtownik.android.nav.PostDetail
import pl.hejtownik.android.nav.mainTabs
import pl.hejtownik.designsystem.component.HejtoBottomBar
import pl.hejtownik.designsystem.component.NavBarItem
import pl.hejtownik.designsystem.component.rememberBottomBarScroll
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class ShellNavigationTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private val context: Application = ApplicationProvider.getApplicationContext()
    private var currentStack: List<NavKey>? = null
    private val backStackSeen: List<NavKey> get() = currentStack!!.toList()
    private var searchTaps = 0
    private var composeTaps = 0

    @Composable
    private fun Shell() {
        HejtownikTheme {
            val backStack = rememberNavBackStack(MainDestination.Feed)
            currentStack = backStack
            val (barState, _) = rememberBottomBarScroll()
            val items = listOf(
                NavBarItem(HejtoIcons.Home, stringResource(R.string.title_feed)),
                NavBarItem(HejtoIcons.Notifications, stringResource(R.string.title_notifications)),
                NavBarItem(HejtoIcons.Person, stringResource(R.string.title_profile)),
            )
            Box(Modifier.fillMaxSize()) {
                Column(Modifier.align(Alignment.TopStart)) {
                    Text(backStack.last().toString(), Modifier.testTag("top"))

                    TextButton(onClick = { MainBackStack.openPost(backStack, "ala-ma-kota") }, modifier = Modifier.testTag("push-button")) { Text("push") }
                    TextButton(onClick = { backStack.removeAt(backStack.lastIndex) }, modifier = Modifier.testTag("pop-button")) { Text("pop") }
                }
                if (MainBackStack.showsShellChrome(backStack)) {
                    HejtoBottomBar(
                        items = items,
                        selectedIndex = MainBackStack.selectedIndex(backStack),
                        onSelect = { MainBackStack.selectTopLevel(backStack, mainTabs[it]) },
                        onSearch = { searchTaps++ },
                        onCompose = { composeTaps++ },
                        searchDescription = stringResource(R.string.search_open),
                        composeDescription = stringResource(R.string.compose_fab_new_post),
                        state = barState,
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }
        }
    }

    private fun tab(label: String) = compose.onNodeWithContentDescription(label)

    @Test
    fun theFeedTabStartsSelectedAndATapOnAnotherTabSelectsItAndDeselectsTheFirst() {
        compose.setContent { Shell() }
        tab("Główna").assertIsSelected()
        tab("Powiadomienia").assertIsNotSelected()
        tab("Powiadomienia").performClick()
        tab("Powiadomienia").assertIsSelected()
        tab("Główna").assertIsNotSelected()
        compose.onNodeWithTag("top").assertTextEquals(MainDestination.Notifications.toString())
        tab("Profil").performClick()
        tab("Profil").assertIsSelected()
        assertEquals(listOf<NavKey>(MainDestination.Feed, MainDestination.Profile), backStackSeen)
    }

    @Test
    fun theSearchAndComposeButtonsAreReachableByTheirSpokenNames() {
        compose.setContent { Shell() }
        compose.onNodeWithContentDescription(context.getString(R.string.search_open)).performClick()
        compose.onNodeWithContentDescription(context.getString(R.string.compose_fab_new_post)).performClick()
        assertEquals(1, searchTaps)
        assertEquals(1, composeTaps)
    }

    @Test
    fun aPostOnTopHidesTheBarAndPoppingItBringsTheBarAndTheSelectedTabBack() {
        compose.setContent { Shell() }
        tab("Profil").performClick()
        compose.onNodeWithTag("push-button").performClick()
        assertTrue(backStackSeen.last() is PostDetail)
        tab("Profil").assertDoesNotExist()
        compose.onNodeWithTag("pop-button").performClick()
        tab("Profil").assertIsSelected()
    }

    @Test
    fun theBackStackSurvivesProcessDeathWithATabAndAPostOnIt() {
        val tester = StateRestorationTester(compose)
        tester.setContent { Shell() }
        tab("Powiadomienia").performClick()
        compose.onNodeWithTag("push-button").performClick()
        val before = backStackSeen
        assertTrue(before.last() is PostDetail, "a post is on top before the restoration")

        tester.emulateSavedInstanceStateRestore()

        assertEquals(before, backStackSeen, "the same stack, the same post, after the process was recreated")
        compose.onNodeWithTag("pop-button").performClick()
        tab("Powiadomienia").assertIsSelected()
    }

    @Test
    fun theDrawerKeepsItsEntriesAndTellsTheChosenOneToTheShell() {
        var chosen: DrawerTarget? = null
        compose.setContent {
            HejtownikTheme {
                MainNavigationDrawer(
                    drawerState = DrawerState(DrawerValue.Open),
                    selected = DrawerTarget.Search,
                    counts = DrawerCounts(),
                    onSelect = { chosen = it },
                ) { Text("content") }
            }
        }
        compose.onNodeWithText(context.getString(R.string.settings_open)).assertIsDisplayed().performClick()
        assertEquals(DrawerTarget.Settings, chosen)
    }
}
