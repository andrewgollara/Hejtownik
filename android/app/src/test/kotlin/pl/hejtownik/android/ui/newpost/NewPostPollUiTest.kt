package pl.hejtownik.android.ui.newpost

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.android.newpost.ComposePostUiState
import pl.hejtownik.android.newpost.PollDraft
import pl.hejtownik.android.newpost.PostKind
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.assertEquals
import kotlin.test.assertNull

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class NewPostPollUiTest {
    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose: ComposeContentTestRule get() = rules.compose

    private var state by mutableStateOf(ComposePostUiState(text = "Wpis"))
    private var lastPoll: PollDraft? = null

    private fun host(initial: ComposePostUiState = ComposePostUiState(text = "Wpis"), actions: PollActions? = null) {
        state = initial
        val polls = actions ?: PollActions(
            onToggle = { on -> state = state.copy(poll = if (on) PollDraft() else null) },
            onChange = { draft ->
                lastPoll = draft
                state = state.copy(poll = draft)
            },
        )
        compose.setContent {
            HejtownikTheme(dynamicColor = false) {
                ComposePostContent(
                    state = state,
                    pickedImageLoader = null,
                    onKindChange = {},
                    onOpenCommunityPicker = {},
                    onForgetCommunity = {},
                    onTitleChange = {},
                    onLinkChange = {},
                    onTextChange = {},
                    onNsfwChange = {},
                    onPickImages = {},
                    onRemoveImage = {},
                    onPublish = {},
                    onClose = {},
                    onDiscard = {},
                    onKeepEditing = {},
                    poll = polls,
                )
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun theSectionStartsAsAButtonAndOpensWithTwoAnswers() {
        host()
        compose.onNodeWithText("Dodaj ankietę").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Pytanie").assertExists()
        compose.onNodeWithText("Odpowiedź 1").assertExists()
        compose.onNodeWithText("Odpowiedź 2").assertExists()
        compose.onNodeWithText("Usuń ankietę").assertExists()
        compose.onNodeWithContentDescription("Usuń odpowiedź 1").assertIsNotEnabled()
    }

    @Test
    fun whatIsTypedReachesTheView() {
        host(ComposePostUiState(text = "Wpis", poll = PollDraft()))
        compose.onNodeWithText("Pytanie").performTextInput("Kawa czy herbata?")
        compose.onNodeWithText("Odpowiedź 1").performTextInput("Kawa")
        compose.waitForIdle()
        assertEquals(PollDraft("Kawa czy herbata?", listOf("Kawa", "")), lastPoll)
    }

    @Test
    fun answersCanBeAddedUpToTenAndRemovedDownToTwo() {
        host(ComposePostUiState(text = "Wpis", poll = PollDraft()))
        repeat(8) { compose.onNodeWithText("Dodaj odpowiedź").performScrollTo().performClick() }
        compose.waitForIdle()
        assertEquals(10, lastPoll?.options?.size)
        compose.onNodeWithText("Odpowiedź 10").assertExists()
        compose.onNodeWithText("Dodaj odpowiedź").assertIsNotEnabled()
        repeat(8) { compose.onNodeWithContentDescription("Usuń odpowiedź 1").performScrollTo().performClick() }
        compose.waitForIdle()
        assertEquals(2, lastPoll?.options?.size)
        compose.onNodeWithContentDescription("Usuń odpowiedź 1").assertIsNotEnabled()
        compose.onNodeWithText("Dodaj odpowiedź").assertIsEnabled()
    }

    @Test
    fun anAnswerIsCutAtTheLimit() {
        host(ComposePostUiState(text = "Wpis", poll = PollDraft()))
        compose.onNodeWithText("Odpowiedź 1").performTextInput("a".repeat(250))
        compose.waitForIdle()
        assertEquals(191, lastPoll?.options?.first()?.length)
        compose.onAllNodesWithText("191 z 191").assertCountEquals(1)
    }

    @Test
    fun theSectionCanBeTakenAwayAgain() {
        host(ComposePostUiState(text = "Wpis", poll = PollDraft()))
        compose.onNodeWithText("Usuń ankietę").performClick()
        compose.waitForIdle()
        assertNull(state.poll)
        compose.onNodeWithText("Dodaj ankietę").assertExists()
    }

    @Test
    fun theTouchTargetsOfTheControlsAreBigEnough() {
        host(ComposePostUiState(text = "Wpis", poll = PollDraft()))
        for (description in listOf("Usuń odpowiedź 1", "Usuń odpowiedź 2")) {
            compose.onNodeWithContentDescription(description).assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        }
    }

    @Test
    fun aLinkPostAndAnEditOfferNoPoll() {
        host(ComposePostUiState(text = "Wpis", kind = PostKind.Link))
        compose.onAllNodesWithText("Dodaj ankietę").assertCountEquals(0)
    }

    @Test
    fun anEditOffersNoPoll() {
        host(ComposePostUiState(text = "Wpis", editSlug = "moj-wpis"))
        compose.onAllNodesWithText("Dodaj ankietę").assertCountEquals(0)
    }

    @Test
    fun withoutPollActionsTheFormHasNoSection() {
        compose.setContent {
            HejtownikTheme(dynamicColor = false) {
                ComposePostContent(
                    state = ComposePostUiState(text = "Wpis"),
                    pickedImageLoader = null,
                    onKindChange = {},
                    onOpenCommunityPicker = {},
                    onForgetCommunity = {},
                    onTitleChange = {},
                    onLinkChange = {},
                    onTextChange = {},
                    onNsfwChange = {},
                    onPickImages = {},
                    onRemoveImage = {},
                    onPublish = {},
                    onClose = {},
                    onDiscard = {},
                    onKeepEditing = {},
                )
            }
        }
        compose.onAllNodesWithText("Dodaj ankietę").assertCountEquals(0)
    }
}
