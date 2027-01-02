package pl.hejtownik.android.commandcenter

import android.app.Application
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.onNodeWithText
import kotlinx.coroutines.Dispatchers
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.android.interact.SnackbarController
import pl.hejtownik.android.profile.toViewerAccount
import pl.hejtownik.android.settings.MemoryLocalSettings
import pl.hejtownik.android.ui.commandcenter.CommandCenterScreen
import pl.hejtownik.core.livewatch.LiveHistory
import pl.hejtownik.core.livewatch.LiveProfile
import pl.hejtownik.core.livewatch.source.LiveFeed
import pl.hejtownik.core.model.Account
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w360dp-h900dp-xxhdpi")
class CommandCenterScreenGuardTest {
    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private class Sessions : CommandCenterSessions {
        val opened = mutableListOf<Pair<CommandCenterSession, FakeFetcher>>()

        override fun open(profile: LiveProfile): CommandCenterSession {
            val clock = kotlin.time.Clock.System
            val feed = LiveFeed()
            val fetcher = FakeFetcher(clock, feed)
            val session = CommandCenterSession(
                fetcher = fetcher, feed = feed, history = LiveHistory(clock), clock = clock, dispatcher = Dispatchers.Default,
                dayOf = { it.toEpochMilliseconds() / 86_400_000L }, profile = profile,
            )
            opened += session to fetcher
            return session
        }
    }

    private fun viewer(vararg roles: String) = ViewerStore().also { it.setAccount(Account(username = "who", roles = roles.toList()).toViewerAccount()) }

    @Test
    fun aPlainUserSeesNoPanelAndSendsNothing() {
        val sessions = Sessions()
        var backs = 0
        val vm = CommandCenterViewModel(sessions, viewer("ROLE_USER"), MemoryLocalSettings(), SnackbarController())
        compose.setContent { HejtownikTheme(dynamicColor = false) { CommandCenterScreen(onBack = { backs++ }, viewModel = vm) } }
        compose.waitForIdle()
        compose.onNodeWithText("Oczekujące zgłoszenia").assertDoesNotExist()
        compose.onNodeWithText("Wstrzymaj").assertDoesNotExist()
        compose.onNodeWithText("Centrum dowodzenia jest niedostępne").assertIsDisplayed()
        assertTrue(backs >= 1, "the screen goes back at once")
        assertEquals(0, sessions.opened.size, "no session, so no request")
    }

    @Test
    fun aModeratorGetsTheControlsAndAScreenThatCannotBeCaptured() {
        val sessions = Sessions()
        val vm = CommandCenterViewModel(sessions, viewer("ROLE_MODERATOR_1"), MemoryLocalSettings(), SnackbarController())
        compose.setContent { HejtownikTheme(dynamicColor = false) { CommandCenterScreen(onBack = {}, viewModel = vm) } }
        compose.waitForIdle()
        compose.onNodeWithText("Wstrzymaj").assertIsDisplayed()
        compose.onNodeWithText("Zwykły").assertIsDisplayed()
        val activity = (compose as AndroidComposeTestRule<*, *>).activity as ComponentActivity
        assertTrue(activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0, "FLAG_SECURE is on")
        sessions.opened.forEach { it.first.close() }
    }
}
