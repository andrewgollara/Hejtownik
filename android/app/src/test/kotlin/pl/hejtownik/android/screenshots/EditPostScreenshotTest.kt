package pl.hejtownik.android.screenshots

import android.app.Application
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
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
import pl.hejtownik.android.community.CommunityPick
import pl.hejtownik.android.newpost.AttachedImage
import pl.hejtownik.android.newpost.AttachmentStatus
import pl.hejtownik.android.newpost.ComposePostUiState
import pl.hejtownik.android.newpost.EditBaseline
import pl.hejtownik.android.newpost.Phase
import pl.hejtownik.android.newpost.PostKind
import pl.hejtownik.android.newpost.PublishError
import pl.hejtownik.android.interact.FailureReason
import pl.hejtownik.android.owncontent.EditProblem
import pl.hejtownik.android.ui.newpost.ComposePostContent
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.ThemeMode
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class EditPostScreenshotTest {
    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private var closed = 0
    private var discarded = 0
    private var keptEditing = 0
    private var retried = 0

    private val community = CommunityPick("hydepark", "Hydepark")

    private fun kept(id: Int) = AttachedImage(id = id, uri = "", status = AttachmentStatus.Uploaded("img-$id"))

    private val opened = ComposePostUiState(
        text = "Hej @ala, to jest **wpis** o #kot\n\n- jeden\n- dwa",
        editSlug = "moj",
        community = community,
        images = listOf(kept(0), kept(1)),
        baseline = EditBaseline(text = "Hej @ala, to jest **wpis** o #kot\n\n- jeden\n- dwa", title = "", nsfw = false, imageIds = listOf(0, 1)),
    )

    private val changed = opened.copy(text = opened.text + "\n\ndopisek", nsfw = true, images = listOf(kept(1)))

    private fun content(state: ComposePostUiState, fontScale: Float = 1f, mode: ThemeMode = ThemeMode.Light, name: String? = null) {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                KoinApplication(application = { modules(module { single { ViewerStore() } }) }) {
                    HejtownikTheme(themeMode = mode, dynamicColor = false) {
                        Surface { Screen(state) }
                    }
                }
            }
        }
        compose.waitForIdle()
        if (name != null) compose.onRoot().shoot("$name-${if (mode == ThemeMode.Dark) "dark" else "light"}")
    }

    @Composable
    private fun Screen(state: ComposePostUiState) {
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
            onClose = { closed++ },
            onDiscard = { discarded++ },
            onKeepEditing = { keptEditing++ },
            onRetryLoad = { retried++ },
        )
    }

    @Test
    fun theEditorIsTheNewPostScreenFilledWithThePostAndOffersNothingAnEditCannotChange() {
        content(opened, name = "edit-post")
        compose.onNodeWithText("Edytuj wpis").assertExists()
        compose.onNodeWithText("Hej @ala, to jest **wpis** o #kot", substring = true).assertExists()
        compose.onNodeWithText("Zapisz").assertIsNotEnabled()
        compose.onNodeWithText("Wybierz społeczność").assertDoesNotExist()
        compose.onNodeWithText("Znalezisko").assertDoesNotExist()
        compose.onNodeWithText("Dodaj zdjęcia").assertExists()
        compose.onNodeWithText("Treści 18+").assertExists()
        compose.onNodeWithContentDescription("Zamknij bez zapisywania").assertExists()
    }

    @Test
    fun savingIsOfferedOnlyAfterAChange() {
        content(changed, name = "edit-post-changed")
        compose.onNodeWithText("Zapisz").assertIsEnabled()
        compose.onNodeWithText("Opublikuj").assertDoesNotExist()
    }

    @Test
    fun theEditorInTheDarkTheme() = content(changed, mode = ThemeMode.Dark, name = "edit-post-changed")

    @Test
    fun theEditorAtALargeFont() = content(changed, fontScale = 2f, name = "edit-post-font2")

    @Test
    fun aLinkPostShowsItsTitleButNotItsAddress() {
        content(
            opened.copy(kind = PostKind.Link, title = "Tytuł znaleziska", link = "https://a.pl/x", images = listOf(kept(0)), baseline = opened.baseline!!.copy(title = "Tytuł znaleziska", imageIds = listOf(0))),
            name = "edit-link-post",
        )
        compose.onNodeWithText("Tytuł znaleziska", substring = true).assertExists()
        compose.onNodeWithText("Adres znaleziska").assertDoesNotExist()
    }

    @Test
    fun leavingWithChangesAsksOnceInWordsAboutChanges() {
        content(changed.copy(confirmingDiscard = true), name = "edit-post-discard")
        compose.onNodeWithText("Odrzucić zmiany?").assertExists()
        compose.onNodeWithText("Wróć do edycji").performClick()
        assertEquals(1, keptEditing)
        compose.onNodeWithText("Odrzuć").performClick()
        assertEquals(1, discarded)
    }

    @Test
    fun theCloseButtonAsksTheScreenToLeave() {
        content(opened)
        compose.onNodeWithContentDescription("Zamknij bez zapisywania").performClick()
        assertEquals(1, closed)
    }

    @Test
    fun aRefusedSaveShowsInTheWordsOfASaveAndKeepsTheText() {
        content(changed.copy(error = PublishError.Failed(FailureReason.Other)), name = "edit-post-error")
        compose.onNodeWithText("Nie udało się zapisać zmian.").assertExists()
        compose.onNodeWithText("dopisek", substring = true).assertExists()
    }

    @Test
    fun whileThePostLoadsTheScreenShowsAProgressIndicator() {
        content(ComposePostUiState(editSlug = "moj", phase = Phase.Loading), name = "edit-post-loading")
        compose.onNodeWithContentDescription("Wczytywanie").assertExists()
        compose.onNodeWithText("Zapisz").assertIsNotEnabled()
    }

    @Test
    fun aPostThatCouldNotBeLoadedOffersATryAgain() {
        content(ComposePostUiState(editSlug = "moj", phase = Phase.Loading, loadProblem = EditProblem.Network), name = "edit-post-load-failed")
        compose.onNodeWithText("Brak połączenia. Spróbuj ponownie.").assertExists()
        compose.onNodeWithText("Spróbuj ponownie").performClick()
        assertEquals(1, retried)
    }
}
