package pl.hejtownik.android.ui.settings

import android.app.Application
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.android.settings.buildLoreLibrary
import pl.hejtownik.android.settings.parseLoreGuide
import pl.hejtownik.designsystem.component.InfoNoteScrimTag
import pl.hejtownik.designsystem.theme.HejtownikTheme

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class LoreGuideScreenTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose: ComposeContentTestRule get() = rules.compose

    private val library = buildLoreLibrary(
        parseLoreGuide(
            """
            # Lore

            Krótki wstęp.

            **Informacja:** Dłuższe objaśnienie całej biblioteki.

            ## Pochodzenie

            ### Wpis z notką

            Treść wpisu.

            **Informacja:** Uwaga na marginesie.

            Źródło: x. Status: potwierdzone.

            ### Wpis bez notki

            Inna treść.

            Źródło: x. Status: potwierdzone.
            """.trimIndent(),
        ),
    )

    private fun show() = compose.setContent {
        HejtownikTheme(dynamicColor = false) { LoreGuideContent(library = library, onLinkClick = {}) }
    }

    private fun openCategory() = compose.onNodeWithText("Pochodzenie").performClick()

    @Test
    fun anEntryWithANoteHasAnInfoIconThatOpensItAndAnEntryWithoutOneHasNone() {
        show()
        openCategory()

        compose.onNodeWithContentDescription("Informacje: Wpis z notką").assertHasClickAction()
        compose.onNodeWithContentDescription("Informacje: Wpis bez notki").assertDoesNotExist()
        compose.onNodeWithText("Uwaga na marginesie.").assertDoesNotExist()

        compose.onNodeWithContentDescription("Informacje: Wpis z notką").performClick()
        compose.onNodeWithText("Uwaga na marginesie.").assertExists()
        compose.onNodeWithTag(InfoNoteScrimTag).performClick()
        compose.onNodeWithText("Uwaga na marginesie.").assertDoesNotExist()
    }

    @Test
    fun theLongIntroductionOpensFromTheGuidesTitle() {
        show()
        compose.onNodeWithText("Dłuższe objaśnienie całej biblioteki.").assertDoesNotExist()

        compose.onNodeWithContentDescription("Informacje: Lore").performClick()

        compose.onNodeWithText("Dłuższe objaśnienie całej biblioteki.").assertExists()
    }
}
