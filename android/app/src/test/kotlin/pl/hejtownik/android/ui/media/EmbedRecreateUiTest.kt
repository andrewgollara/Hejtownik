package pl.hejtownik.android.ui.media

import android.app.Application
import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import pl.hejtownik.android.media.playbackId
import pl.hejtownik.android.settings.EmbedPolicy
import pl.hejtownik.designsystem.component.MediaUi
import pl.hejtownik.designsystem.theme.HejtownikTheme

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class EmbedRecreateUiTest {

    private val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val chain: RuleChain = RuleChain
        .outerRule(object : ExternalResource() {
            override fun before() {
                val app = ApplicationProvider.getApplicationContext<Application>()
                shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app.packageName, ComponentActivity::class.java.name))
            }
        })
        .around(compose)

    private val url = "https://youtu.be/dQw4w9WgXcQ"
    private val id = playbackId("post", "link:$url")
    private val preview = MediaUi.LinkPreview(
        key = "link:$url", url = url, host = "youtu.be", site = "YouTube", title = null, description = null,
        imageUrl = null, faviconUrl = null, showPlayBadge = true,
    )
    private val card = hasContentDescription("Odtwórz film: youtu.be") and hasClickAction()
    private val player = hasContentDescription("Odtwarzacz YouTube")

    private fun ComponentActivity.showMedia(policy: EmbedPolicy) {
        setContent {
            HejtownikTheme {
                CompositionLocalProvider(LocalEmbedPolicy provides policy) {
                    PlayableMedia(preview, id, rememberMediaPlayback())
                }
            }
        }
    }

    @Test
    fun aRotationKeepsThePlayerOfAPlayingVideoUnderAlways() {
        compose.activityRule.scenario.onActivity { it.showMedia(EmbedPolicy.Always) }
        compose.onNode(card).performClick()
        compose.waitForIdle()
        compose.onNode(player).assertIsDisplayed()

        compose.activityRule.scenario.recreate()
        compose.activityRule.scenario.onActivity { it.showMedia(EmbedPolicy.Always) }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(3_000)
        compose.waitForIdle()

        compose.onAllNodes(card).assertCountEquals(0)
        compose.onNode(player).assertIsDisplayed()
    }

    @Test
    fun aRotationOnThePlaceholderKeepsThePlaceholderAndPlayThenOpensThePlayer() {
        compose.activityRule.scenario.onActivity { it.showMedia(EmbedPolicy.Ask) }
        compose.onNode(card).performClick()
        compose.onAllNodesWithText("Odtwórz").assertCountEquals(1)
        compose.onNode(player).assertDoesNotExist()

        compose.activityRule.scenario.recreate()
        compose.activityRule.scenario.onActivity { it.showMedia(EmbedPolicy.Ask) }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(3_000)
        compose.waitForIdle()

        compose.onAllNodesWithText("Odtwórz").assertCountEquals(1)
        compose.onNode(player).assertDoesNotExist()
        compose.onAllNodesWithText("Odtwórz")[0].performClick()
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(3_000)
        compose.waitForIdle()
        compose.onAllNodes(card).assertCountEquals(0)
        compose.onNode(player).assertIsDisplayed()
    }

    @Test
    fun aRotationWhileAVideoPlaysUnderAskKeepsThePlayerAndDoesNotAskAgain() {
        compose.activityRule.scenario.onActivity { it.showMedia(EmbedPolicy.Ask) }
        compose.onNode(card).performClick()
        compose.onAllNodesWithText("Odtwórz")[0].performClick()
        compose.waitForIdle()
        compose.onNode(player).assertIsDisplayed()

        compose.activityRule.scenario.recreate()
        compose.activityRule.scenario.onActivity { it.showMedia(EmbedPolicy.Ask) }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(3_000)
        compose.waitForIdle()

        compose.onAllNodesWithText("Odtwórz").assertCountEquals(0)
        compose.onAllNodes(card).assertCountEquals(0)
        compose.onNode(player).assertIsDisplayed()
    }

    @Test
    fun theAppLeavingTheForegroundEndsThePlaybackAndTheConsentSoItAsksAgain() {
        compose.activityRule.scenario.onActivity { it.showMedia(EmbedPolicy.Ask) }
        compose.onNode(card).performClick()
        compose.onAllNodesWithText("Odtwórz")[0].performClick()
        compose.waitForIdle()
        compose.onNode(player).assertIsDisplayed()

        compose.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
        compose.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        compose.waitForIdle()
        compose.onNode(player).assertDoesNotExist()
        compose.onNode(card).performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText("Odtwórz").assertCountEquals(1)
        compose.onNode(player).assertDoesNotExist()
    }
}
