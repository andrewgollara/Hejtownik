package pl.hejtownik.android.ui.settings

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.text.TextLayoutResult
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
import pl.hejtownik.android.messages.BubbleOfferState
import pl.hejtownik.android.messages.notify.SystemNotificationStatus
import pl.hejtownik.android.settings.AccountPanel
import pl.hejtownik.android.settings.AppVersion
import pl.hejtownik.android.settings.EliteSettings
import pl.hejtownik.android.settings.LocalSettings
import pl.hejtownik.android.settings.MessagingPanel
import pl.hejtownik.android.settings.MessagingSettings
import pl.hejtownik.android.settings.QuietHoursSetting
import pl.hejtownik.android.settings.SettingsUiState
import pl.hejtownik.core.model.AccountSettings
import pl.hejtownik.core.model.MessagingAccess
import pl.hejtownik.designsystem.component.HejtoSettingsGroupSurface
import pl.hejtownik.designsystem.component.SettingsCaptionTag
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class SettingsCaptionsTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose: ComposeContentTestRule get() = rules.compose

    private val member = SettingsUiState(
        local = LocalSettings(elite = EliteSettings(unlocked = true), hejtoTinder = true, dynamicColor = true),
        accountName = "kasia",
        account = AccountPanel.Ready(AccountSettings()),
        passwordStored = true,
    )

    private val states: Map<String, SettingsUiState> = mapOf(
        "guest" to SettingsUiState(local = LocalSettings(hejtoTinder = true)),
        "member" to member,
        "member without a stored password, messages unchecked" to member.copy(
            passwordStored = false,
            messaging = MessagingPanel(
                settings = MessagingSettings(messagingEnabledByUser = true, repliesEnabled = true, quietHours = QuietHoursSetting(enabled = true), bubblesEnabled = true),
                bubblesAvailable = true,
                system = SystemNotificationStatus(appAllowed = false, messagesChannelOn = false, repliesChannelOn = false, bubblesAllowed = false),
            ),
        ),
        "member refused by the messages" to member.copy(
            messaging = MessagingPanel(
                settings = MessagingSettings(messagingEnabledByUser = true),
                access = MessagingAccess.NoAccess(at = null),
                bubblesAvailable = true,
                system = SystemNotificationStatus(bubblesAllowed = false),
                offer = BubbleOfferState.Hidden,
            ),
        ),
        "member whose notifications the system blocks" to member.copy(
            messaging = MessagingPanel(
                settings = MessagingSettings(messagingEnabledByUser = true),
                access = MessagingAccess.Verified,
                system = SystemNotificationStatus(appAllowed = false),
            ),
        ),
        "member on an Android without bubbles" to member.copy(messaging = MessagingPanel(access = MessagingAccess.Verified, bubblesAvailable = false)),
    )

    private fun captionsOf(state: SettingsUiState): List<SemanticsNode> {
        val scope = SettingsGroupScope(state = state, version = AppVersion(name = "0.1.0", code = 1), actions = SettingsActions())
        val groups = settingsGroups(scope)
        compose.setContent {
            KoinApplication(application = { modules(module { single { ViewerStore() } }) }) {
                HejtownikTheme(dynamicColor = false) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        for (group in groups) HejtoSettingsGroupSurface(content = group.content)
                    }
                }
            }
        }
        return compose.onAllNodes(hasTestTag(SettingsCaptionTag), useUnmergedTree = true).fetchSemanticsNodes()
    }

    private fun assertOneLine(name: String) {
        val captions = captionsOf(states.getValue(name))
        assertTrue(captions.isNotEmpty(), "$name: no captions were found")
        for (node in captions) {
            val lines = node.lineCount()
            assertEquals(1, lines, "$name: \"${node.text()}\" takes $lines lines")
        }
    }

    @Test
    fun aGuestsRowsShowOneCaptionLineAtMost() = assertOneLine("guest")

    @Test
    fun aMembersRowsShowOneCaptionLineAtMost() = assertOneLine("member")

    @Test
    fun theRowsOfAMemberWithTheMessagesSwitchedOnShowOneCaptionLineAtMost() = assertOneLine("member without a stored password, messages unchecked")

    @Test
    fun theRowsOfAMemberRefusedByTheMessagesShowOneCaptionLineAtMost() = assertOneLine("member refused by the messages")

    @Test
    fun theRowsOfAMemberWhoseNotificationsTheSystemBlocksShowOneCaptionLineAtMost() = assertOneLine("member whose notifications the system blocks")

    @Test
    fun theMessagesSwitchSaysThatTheSystemBlocksTheNotifications() {
        captionsOf(states.getValue("member whose notifications the system blocks"))
        compose.onNode(hasText("Powiadomienia o wiadomościach") and hasText("Zablokowane w systemie")).assertExists()
    }

    @Test
    fun theRowsOnAnAndroidWithoutBubblesShowOneCaptionLineAtMost() = assertOneLine("member on an Android without bubbles")

    @Test
    fun everyGroupOfTheScreenIsWalked() {
        val ids = states.values.flatMap { state ->
            settingsGroups(SettingsGroupScope(state, AppVersion(name = "0.1.0", code = 1), SettingsActions())).map { it.id }
        }.toSet()
        assertEquals(
            setOf("appearance", "behaviour", "privacy", "hejto_account", "content", "notifications", "messages", "tinder", "hejtostats", "command_center", "account", "about", "elite"),
            ids,
        )
    }

    private fun SemanticsNode.text(): String = config[SemanticsProperties.Text].joinToString(" ") { it.text }

    private fun SemanticsNode.lineCount(): Int {
        val results = mutableListOf<TextLayoutResult>()
        val read = config[SemanticsActions.GetTextLayoutResult].action
        checkNotNull(read) { "no text layout for ${text()}" }(results)
        return results.single().lineCount
    }
}
