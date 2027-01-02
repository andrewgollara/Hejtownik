package pl.hejtownik.android.ui.settings

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.ComposeContentTestRule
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
import pl.hejtownik.designsystem.component.HejtoSettingsGroupSurface
import pl.hejtownik.designsystem.component.HejtoSettingsHeader
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class SettingsNotesAuditTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose: ComposeContentTestRule get() = rules.compose

    private val member = SettingsUiState(
        local = LocalSettings(elite = EliteSettings(unlocked = true), hejtoTinder = true),
        accountName = "kasia",
        account = AccountPanel.Ready(AccountSettings()),
        passwordStored = false,
        messaging = MessagingPanel(bubblesAvailable = true),
    )

    private val expected = setOf(

        "Prywatność i śledzenie", "Treści", "Powiadomienia",

        "Ruchome awatary", "Ruchome obrazki (GIF)", "Rangi autorów", "Podglądy z innych stron", "Wycisz słowa i tagi",

        "Osadzenia z zewnątrz", "Sygnały prywatności", "Co robi aplikacja", "Wzór sprzeciwu (RODO)",

        "Domyślne sortowanie", "Domyślny rodzaj wpisów", "Pasek powiadomień", "Tygodniowe podsumowanie e-mailem",

        "Powiadomienia o wiadomościach", "Tylko od osób, które obserwuję", "Jak często sprawdzać", "Treść w powiadomieniu", "Dymki jak w Messengerze",

        "Hasło nie jest zapisane",

        "Tryb pokazowy",

        "Teksty pamiątkowe", "Biblioteka lore", "Przypomnienia o wyzwaniach", "Kierowanie ruchu", "Zablokuj opcje elitarne",

        "Włącz Hejto Tinder",
    )

    @Test
    fun theInfoIconsOfAMembersSettingsAreExactlyTheOnesThatAddSomething() {
        val groups = settingsGroups(SettingsGroupScope(member, AppVersion(name = "0.1.0", code = 1), SettingsActions(), routeRows = true))
        compose.setContent {
            KoinApplication(application = { modules(module { single { ViewerStore() } }) }) {
                HejtownikTheme(dynamicColor = false) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        for (group in groups) {
                            HejtoSettingsHeader(stringResource(group.titleRes), infoNote = group.infoRes?.let { stringResource(it) })
                            HejtoSettingsGroupSurface(content = group.content)
                        }
                    }
                }
            }
        }
        val titles = compose.onAllNodes(androidx.compose.ui.test.SemanticsMatcher("an info icon") {
            it.config.getOrNull(SemanticsProperties.ContentDescription)?.any { d -> d.startsWith("Informacje: ") } == true
        }, useUnmergedTree = true).fetchSemanticsNodes()
            .map { node -> node.config[SemanticsProperties.ContentDescription].first().removePrefix("Informacje: ") }
        assertEquals(expected.sorted(), titles.sorted(), "the info icons of the settings changed")
    }
}
