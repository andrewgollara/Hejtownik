package pl.hejtownik.android.ui.reactions

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.android.feed.FeedError
import pl.hejtownik.android.reactions.ReactionsUiState
import pl.hejtownik.android.search.UserResultUi
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class ReactionsContentTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private fun user(name: String) = UserResultUi(name, null, "Tytan", "#fd7401", false, false, false, null, 0)

    private fun show(state: ReactionsUiState, opened: MutableList<String> = mutableListOf(), retries: MutableList<Unit> = mutableListOf()) {
        compose.setContent {
            HejtownikTheme {
                ReactionsContent(
                    state = state,
                    onOpenUser = { opened += it },
                    onRetry = { retries += Unit },
                    onLoadNext = {},
                    onClose = {},
                )
            }
        }
    }

    @Test
    fun peopleAreListedWithTheirRankAndATapOpensTheProfile() {
        val opened = mutableListOf<String>()
        show(ReactionsUiState(loading = false, users = listOf(user("ala"), user("ola")), total = 2, endReached = true), opened)
        compose.onNodeWithText("Kto piorunuje").assertIsDisplayed()
        compose.onNodeWithText("ola").performClick()
        assertEquals(listOf("ola"), opened)
    }

    @Test
    fun anEmptyListSaysSo() {
        show(ReactionsUiState(loading = false, endReached = true))
        compose.onNodeWithText("Jeszcze nikt").assertIsDisplayed()
    }

    @Test
    fun anErrorOffersARetry() {
        val retries = mutableListOf<Unit>()
        show(ReactionsUiState(loading = false, error = FeedError.Network), retries = retries)
        compose.onNodeWithText("Spróbuj ponownie").performClick()
        assertEquals(1, retries.size)
    }
}
