package pl.hejtownik.android.screenshots

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import pl.hejtownik.android.ui.newpost.DraftSection
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.onRoot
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
import pl.hejtownik.android.editor.NewPostEntry
import pl.hejtownik.android.newpost.AttachedImage
import pl.hejtownik.android.newpost.ComposePostUiState
import pl.hejtownik.android.ui.newpost.ComposePostContent
import pl.hejtownik.android.ui.newpost.NewPostChoiceDialog
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.ThemeMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class NewPostDraftsScreenshotTest {
    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private val written = ComposePostUiState(
        text = "Ranking najlepszych przepisów na bigos\n\nZaczynam od kapusty kiszonej i #bigos",
        community = CommunityPick("hydepark", "Hydepark"),
        images = listOf(AttachedImage(0, "content://picker/1")),
    )

    private fun content(name: String, fontScale: Float = 1f, body: @Composable () -> Unit) {
        var mode by mutableStateOf(ThemeMode.Light)
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                KoinApplication(application = { modules(module { single { ViewerStore() } }) }) {
                    HejtoThemed(mode) { body() }
                }
            }
        }
        for (shown in listOf(ThemeMode.Light, ThemeMode.Dark)) {
            mode = shown
            compose.waitForIdle()
            compose.onRoot().shoot("$name-${if (shown == ThemeMode.Dark) "dark" else "light"}")
        }
    }

    @Composable
    private fun HejtoThemed(mode: ThemeMode, body: @Composable () -> Unit) = HejtownikTheme(themeMode = mode, dynamicColor = false) { Surface { body() } }

    @Composable
    private fun Editor(state: ComposePostUiState) = ComposePostContent(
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
        onSaveDraft = {},
    )

    @Test
    fun editorWithADraftButton() = content("new-post-draft") { Editor(written) }

    @Composable
    private fun Section(state: ComposePostUiState) = Column(Modifier.padding(16.dp)) { DraftSection(state = state, onSaveDraft = {}, enabled = true) }

    @Test
    fun draftSection() = content("new-post-draft-section") { Section(written) }

    @Test
    fun draftSectionAtALargeFont() = content("new-post-draft-section-font2", fontScale = 2f) { Section(written) }

    @Test
    fun draftSectionWithNoFreeSlot() = content("new-post-draft-section-full") { Section(written.copy(draftsFull = true)) }

    @Test
    fun askingWithOneDraft() = content("new-post-choice-one") { NewPostChoiceDialog(NewPostEntry.Ask(1, "1", false), {}, {}, {}) }

    @Test
    fun askingWithSeveralDrafts() = content("new-post-choice-many") { NewPostChoiceDialog(NewPostEntry.Ask(4, null, false), {}, {}, {}) }

    @Test
    fun askingWithTheCapReached() = content("new-post-choice-full") { NewPostChoiceDialog(NewPostEntry.Ask(10, null, true), {}, {}, {}) }
}
