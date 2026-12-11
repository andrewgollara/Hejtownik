package pl.hejtownik.android.ui.settings

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
import pl.hejtownik.android.settings.LocalSettings
import pl.hejtownik.android.settings.MessageTextMode
import pl.hejtownik.android.settings.MessagingPanel
import pl.hejtownik.android.settings.MessagingSettings
import pl.hejtownik.android.settings.SettingsUiState
import pl.hejtownik.core.model.AccountSettings
import pl.hejtownik.designsystem.component.HejtoSettingsGroupSurface
import pl.hejtownik.designsystem.theme.HejtownikTheme

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class SettingsNotesTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose: ComposeContentTestRule get() = rules.compose

    private fun member(messaging: MessagingSettings = MessagingSettings()) = SettingsUiState(
        local = LocalSettings(),
        accountName = "kasia",
        account = AccountPanel.Ready(AccountSettings()),
        messaging = MessagingPanel(settings = messaging, bubblesAvailable = true),
    )

    private fun show(state: SettingsUiState) {
        val groups = settingsGroups(SettingsGroupScope(state, AppVersion(name = "0.1.0", code = 1), SettingsActions()))
        compose.setContent {
            KoinApplication(application = { modules(module { single { ViewerStore() } }) }) {
                HejtownikTheme(dynamicColor = false) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        for (group in groups) HejtoSettingsGroupSurface(content = group.content)
                    }
                }
            }
        }
    }

    private fun openNoteOf(title: String) {
        compose.onNodeWithContentDescription("Informacje: $title").performScrollTo().performClick()
    }

    @Test
    fun eachTextModeShowsItsOwnCaptionUnderTheControl() {
        val captions = mapOf(
            MessageTextMode.Always to "Treść widać na ekranie blokady",
            MessageTextMode.HiddenOnLockScreen to "Ukryta, gdy telefon ukrywa treści",
            MessageTextMode.Never to "Treść nigdy się nie pokazuje",
        )
        for ((mode, caption) in captions) {
            assertEquals(caption, stringOf(mode.captionRes))
        }
        show(member(MessagingSettings(textMode = MessageTextMode.Never)))
        compose.onNodeWithText("Treść nigdy się nie pokazuje").performScrollTo().assertExists()
        compose.onNodeWithText("Treść widać na ekranie blokady").assertDoesNotExist()
    }

    @Test
    fun theDefaultTextModeShowsItsCaptionAndTheNoteKeepsAllThreeLinesAndTheNotificationAccessCaveat() {
        show(member())
        compose.onNodeWithText("Ukryta, gdy telefon ukrywa treści").performScrollTo().assertExists()
        openNoteOf("Treść w powiadomieniu")
        compose.onNode(hasText("Historia powiadomień", substring = true)).assertExists()
        compose.onNode(hasText("Pokaż: treść widać", substring = true)).assertExists()
        compose.onNode(hasText("Nigdy: powiadomienie", substring = true)).assertExists()
    }

    @Test
    fun theMessagesSwitchSaysWhatOnMeansWhileItIsOffAndItsNoteNamesTheAndroid13Permission() {
        show(member())
        compose.onNodeWithText("Sprawdzane w tle, z opóźnieniem").performScrollTo().assertExists()
        openNoteOf("Powiadomienia o wiadomościach")
        compose.onNode(hasText("Androidzie 13", substring = true)).assertExists()
        compose.onNode(hasText("z opóźnieniem", substring = true) and hasText("Gdy aplikacja jest zamknięta", substring = true)).assertExists()
    }

    @Test
    fun theSwitchOfMessagesThatIsOnHasNoCaption() {
        show(member(MessagingSettings(messagingEnabledByUser = true)))
        compose.onNodeWithText("Sprawdzane w tle, z opóźnieniem").assertDoesNotExist()
    }

    @Test
    fun thePreviewsFromOtherSitesRowSaysItReachesOtherSitesAndExplainsInItsNote() {
        show(member())
        compose.onNodeWithText("Łączy się z innymi stronami").performScrollTo().assertExists()
        openNoteOf("Podglądy z innych stron")
        compose.onNode(hasText("Obrazki i ikony z innych stron", substring = true)).assertExists()
    }

    @Test
    fun theContentGroupSaysWhereItsSwitchesAreSavedAndTheNoteSaysWhereTheyTakeEffect() {
        show(member())
        compose.onNodeWithText("Zapisywane na koncie Hejto").performScrollTo().assertExists()
        assertContains(stringOf(pl.hejtownik.android.R.string.settings_content_intro), "hejto.pl")
    }

    @Test
    fun theTwoPrivacyRowsKeepAOneLineSummaryNextToTheirNotes() {
        show(member())
        compose.onNodeWithText("Wysyła Sec-GPC i DNT").performScrollTo().assertExists()
        compose.onNodeWithText("Bez reklam i analityki").performScrollTo().assertExists()
        openNoteOf("Sygnały prywatności")
        compose.onNode(hasText("zignorować", substring = true)).assertExists()
    }

    private fun stringOf(id: Int): String = androidx.test.core.app.ApplicationProvider.getApplicationContext<Application>().getString(id)

    private fun assertEquals(expected: String, actual: String) = kotlin.test.assertEquals(expected, actual)

    private fun assertContains(text: String, part: String) = kotlin.test.assertTrue(part in text, "'$part' is not in: $text")
}
