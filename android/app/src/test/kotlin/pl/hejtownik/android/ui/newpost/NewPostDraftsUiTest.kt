package pl.hejtownik.android.ui.newpost

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.android.editor.NewPostEntry
import pl.hejtownik.android.newpost.AttachedImage
import pl.hejtownik.android.newpost.ComposePostUiState
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class NewPostDraftsUiTest {
    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose: ComposeContentTestRule get() = rules.compose

    private var saved = 0
    private var state by mutableStateOf(ComposePostUiState())

    private fun editor(initial: ComposePostUiState) {
        state = initial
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
                    onSaveDraft = { saved++ },
                )
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun theButtonIsOfferedAndAsksForTheSaveOnlyWithSomethingWritten() {
        editor(ComposePostUiState())
        compose.onNodeWithText("Zapisz jako szkic i zamknij").performScrollTo().assertIsNotEnabled()
        state = ComposePostUiState(text = "Wpis")
        compose.waitForIdle()
        compose.onNodeWithText("Zapisz jako szkic i zamknij").performScrollTo().assertIsEnabled().assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(1, saved)
    }

    @Test
    fun theDraftSaysThatPicturesAreNotKeptOnlyWhenThereAreSome() {
        editor(ComposePostUiState(text = "Wpis"))
        compose.onNodeWithText("Zdjęcia nie zapisują się w szkicu", substring = true).assertDoesNotExist()
        state = ComposePostUiState(text = "Wpis", images = listOf(AttachedImage(0, "content://picker/1")))
        compose.waitForIdle()
        compose.onNodeWithText("Zdjęcia nie zapisują się w szkicu", substring = true).performScrollTo().assertExists()
    }

    @Test
    fun withNoFreeSlotTheButtonIsOffAndTheScreenSaysWhy() {
        editor(ComposePostUiState(text = "Wpis", draftsFull = true))
        compose.onNodeWithText("Zapisz jako szkic i zamknij").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("Masz już 10 szkiców", substring = true).performScrollTo().assertExists()
    }

    @Test
    fun anEditOffersNoDraftSection() {
        editor(ComposePostUiState(text = "Wpis", editSlug = "moj"))
        compose.onNodeWithText("Zapisz jako szkic i zamknij").assertDoesNotExist()
    }

    private fun dialog(ask: NewPostEntry.Ask, log: MutableList<String>) {
        compose.setContent {
            HejtownikTheme(dynamicColor = false) {
                NewPostChoiceDialog(ask, onResume = { log += "resume" }, onStartOver = { log += "over" }, onDismiss = { log += "dismiss" })
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun oneDraftIsResumedOrAFreshOneIsStarted() {
        val log = mutableListOf<String>()
        dialog(NewPostEntry.Ask(count = 1, only = "1", full = false), log)
        compose.onNodeWithText("Masz zapisany szkic").assertExists()
        compose.onNodeWithText("Zacznij od nowa").performClick()
        compose.onNodeWithText("Wznów szkic").performClick()
        assertEquals(listOf("over", "resume"), log)
    }

    @Test
    fun severalDraftsSayHowMany() {
        dialog(NewPostEntry.Ask(count = 4, only = null, full = false), mutableListOf())
        compose.onNodeWithText("Masz zapisane szkice (4)").assertExists()
        compose.onNodeWithText("Zacznij od nowa").assertExists()
    }

    @Test
    fun withTheCapReachedStartingOverIsNotOfferedAndTheDialogSaysWhy() {
        val log = mutableListOf<String>()
        dialog(NewPostEntry.Ask(count = 10, only = null, full = true), log)
        compose.onNodeWithText("Masz już 10 szkiców", substring = true).assertExists()
        compose.onNodeWithText("Zacznij od nowa").assertDoesNotExist()
        compose.onNodeWithText("Anuluj").performClick()
        assertEquals(listOf("dismiss"), log)
    }
}
