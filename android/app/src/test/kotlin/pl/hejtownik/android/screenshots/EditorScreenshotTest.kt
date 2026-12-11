package pl.hejtownik.android.screenshots

import android.app.Application
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.android.comment.CommentComposerUiState
import pl.hejtownik.android.editor.MarkupPreview
import pl.hejtownik.android.newpost.ComposePostUiState
import pl.hejtownik.android.newpost.ComposeField
import pl.hejtownik.android.newpost.FieldProblem
import pl.hejtownik.android.newpost.PollDraft
import pl.hejtownik.android.ui.newpost.PollActions
import pl.hejtownik.android.ui.newpost.PollSection
import pl.hejtownik.core.repo.PollProblem
import pl.hejtownik.android.ui.newpost.ComposePostContent
import pl.hejtownik.android.ui.detail.CommentBar
import pl.hejtownik.designsystem.component.FormatAction
import pl.hejtownik.designsystem.component.HejtoEditPreviewSwitch
import pl.hejtownik.designsystem.component.HejtoFormatToolbar
import pl.hejtownik.designsystem.component.HejtoPreviewBox
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.ThemeMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class EditorScreenshotTest {
    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private fun capture(name: String, mode: ThemeMode, fontScale: Float = 1f, content: @Composable () -> Unit) {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                HejtownikTheme(themeMode = mode, dynamicColor = false) { Surface(content = content) }
            }
        }
        compose.waitForIdle()
        compose.onRoot().shoot("$name-${if (mode == ThemeMode.Dark) "dark" else "light"}")
    }

    @Composable
    private fun Toolbars() {
        Column(Modifier.padding(HejtoSpacing.l), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.m)) {
            HejtoFormatToolbar(active = emptySet(), onAction = {}, canUndo = false, canRedo = false, onUndo = {}, onRedo = {})
            HejtoFormatToolbar(
                active = setOf(FormatAction.Bold, FormatAction.Quote),
                onAction = {},
                canUndo = true,
                canRedo = true,
                onUndo = {},
                onRedo = {},
                notice = "Spoiler działa w jednej linii: każda linia dostała własny.",
            )
            HejtoEditPreviewSwitch(previewing = true, onPreviewingChange = {})
        }
    }

    private val everyFormat = "**Pogrubienie**, *kursywa*, ~~przekreślenie~~ i `kod`.\n\n||Spoiler widoczny w podglądzie||\n\n> Cytat\n\n" +
        "- punkt\n- drugi punkt\n\n1. pierwszy\n2. drugi\n\n```\nblok kodu\n```\n\n[link](https://example.com/a%20b) i @ala #kot"

    @Composable
    private fun Preview() {
        Column(Modifier.padding(HejtoSpacing.l)) {
            HejtoPreviewBox { MarkupPreview(text = everyFormat) }
        }
    }

    @Test
    fun toolbarLight() = capture("editor-toolbar", ThemeMode.Light) { Toolbars() }

    @Test
    fun toolbarDark() = capture("editor-toolbar", ThemeMode.Dark) { Toolbars() }

    @Test
    fun toolbarLargeFont() = capture("editor-toolbar-font2", ThemeMode.Light, fontScale = 2f) { Toolbars() }

    @Test
    fun previewLight() = capture("editor-preview", ThemeMode.Light) { Preview() }

    @Test
    fun previewDark() = capture("editor-preview", ThemeMode.Dark) { Preview() }

    @Test
    fun commentBarWithToolbarLight() = capture("editor-comment-bar", ThemeMode.Light) {
        Column(Modifier.padding(HejtoSpacing.l)) {
            CommentBar(state = CommentComposerUiState(draft = "To jest **dobry** komentarz"), onDraftChange = {}, onSend = {}, onClearReply = {}, onRequireLogin = {})
        }
    }

    @Test
    fun commentBarWithToolbarDark() = capture("editor-comment-bar", ThemeMode.Dark) {
        Column(Modifier.padding(HejtoSpacing.l)) {
            CommentBar(state = CommentComposerUiState(draft = "To jest **dobry** komentarz"), onDraftChange = {}, onSend = {}, onClearReply = {}, onRequireLogin = {})
        }
    }

    @Test
    fun commentBarPreviewLight() = capture("editor-comment-bar-preview", ThemeMode.Light) {
        Column(Modifier.padding(HejtoSpacing.l)) {
            CommentBar(
                state = CommentComposerUiState(draft = "To jest **dobry** komentarz\n\n> z cytatem"),
                onDraftChange = {},
                onSend = {},
                onClearReply = {},
                onRequireLogin = {},
                initialPreviewing = true,
            )
        }
    }

    @Test
    fun newPostScreenLargeFont() = capture("editor-new-post-font2", ThemeMode.Light, fontScale = 2f) {
        ComposePostContent(
            state = ComposePostUiState(text = "Pierwszy **wpis**"),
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

    @Composable
    private fun PollForm(poll: PollDraft, problem: PollProblem? = null) {
        val state = ComposePostUiState(
            text = "Co pijecie rano?",
            poll = poll,
            fieldProblems = if (problem == null) emptyMap() else mapOf(ComposeField.Poll to FieldProblem.PollInvalid(problem)),
        )
        Column(Modifier.padding(HejtoSpacing.l)) { PollSection(state = state, actions = PollActions(onToggle = {}, onChange = {}), enabled = true) }
    }

    private val filledPoll = PollDraft("Kawa czy herbata?", listOf("Kawa", "Herbata", ""))

    @Test
    fun pollFormLight() = capture("editor-poll-form", ThemeMode.Light) { PollForm(filledPoll, PollProblem.OptionEmpty) }

    @Test
    fun pollFormDark() = capture("editor-poll-form", ThemeMode.Dark) { PollForm(filledPoll) }

    @Test
    fun pollFormLargeFont() = capture("editor-poll-form-font2", ThemeMode.Light, fontScale = 2f) { PollForm(filledPoll) }
}
