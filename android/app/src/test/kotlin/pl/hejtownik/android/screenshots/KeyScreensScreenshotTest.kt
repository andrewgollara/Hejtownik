package pl.hejtownik.android.screenshots

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import androidx.compose.ui.test.onRoot
import org.junit.Rule
import org.junit.rules.RuleChain
import pl.hejtownik.android.ComposeTestRules
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.hejtownik.android.comment.CommentComposerUiState
import pl.hejtownik.android.detail.CommentsFetch
import pl.hejtownik.android.detail.CommentsUiState
import pl.hejtownik.android.detail.PostDetailUiState
import pl.hejtownik.android.detail.PostLoadState
import pl.hejtownik.android.login.LoginUiState
import pl.hejtownik.android.nav.ContentNavigation
import pl.hejtownik.android.nav.DrawerCounts
import pl.hejtownik.android.nav.DrawerTarget
import pl.hejtownik.android.settings.AccountPanel
import pl.hejtownik.android.settings.AppVersion
import pl.hejtownik.android.settings.LocalSettings
import pl.hejtownik.android.settings.SettingsUiState
import pl.hejtownik.android.settings.ThemeChoice
import pl.hejtownik.android.ui.LoginContent
import pl.hejtownik.android.ui.MainDrawerSheet
import pl.hejtownik.android.ui.detail.CommentBar
import pl.hejtownik.android.ui.detail.PostDetailContent
import pl.hejtownik.android.ui.settings.AboutContent
import pl.hejtownik.android.ui.settings.LoreEntryContent
import pl.hejtownik.android.ui.settings.SettingsActions
import pl.hejtownik.android.ui.settings.SettingsGroupScope
import pl.hejtownik.android.ui.settings.privacyGroup
import pl.hejtownik.android.settings.buildLoreLibrary
import pl.hejtownik.android.settings.parseLoreGuide
import pl.hejtownik.designsystem.component.HejtoSettingsGroupSurface
import pl.hejtownik.designsystem.component.HejtoSettingsHeader
import androidx.compose.ui.res.stringResource
import pl.hejtownik.android.ui.settings.SettingsContent
import pl.hejtownik.android.ui.settings.ThrobberRow
import pl.hejtownik.designsystem.component.ThrobberStyle
import pl.hejtownik.core.model.AccountSettings
import pl.hejtownik.core.model.DefaultSort
import pl.hejtownik.designsystem.component.HejtoPostCard
import pl.hejtownik.designsystem.component.drawStillSheep
import pl.hejtownik.designsystem.component.PostCardUi
import pl.hejtownik.designsystem.component.sampleCardPosts
import pl.hejtownik.designsystem.component.sampleComments
import pl.hejtownik.designsystem.component.samplePostDetail
import pl.hejtownik.designsystem.component.samplePosts
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.ThemeMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class KeyScreensScreenshotTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private fun capture(name: String, mode: ThemeMode, content: @Composable () -> Unit) {
        compose.setContent { HejtownikTheme(themeMode = mode, dynamicColor = false) { Surface(content = content) } }
        compose.waitForIdle()

        repeat(2) { compose.mainClock.advanceTimeByFrame() }
        compose.onRoot().shoot("$name-${if (mode == ThemeMode.Dark) "dark" else "light"}")
    }

    @Test
    fun feedCardLight() = capture("feed-card", ThemeMode.Light) { FeedCards() }

    @Test
    fun feedCardDark() = capture("feed-card", ThemeMode.Dark) { FeedCards() }

    @Test
    fun postScreenLight() = capture("post-screen", ThemeMode.Light) { PostScreen() }

    @Test
    fun postScreenDark() = capture("post-screen", ThemeMode.Dark) { PostScreen() }

    private fun removeAnimations() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        android.provider.Settings.Global.putFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }

    @Test
    fun loginLight() { removeAnimations(); capture("login", ThemeMode.Light) { Login() } }

    @Test
    fun loginDark() { removeAnimations(); capture("login", ThemeMode.Dark) { Login() } }

    @Test
    fun aboutLight() { removeAnimations(); capture("about", ThemeMode.Light) { About() } }

    @Test
    fun aboutDark() { removeAnimations(); capture("about", ThemeMode.Dark) { About() } }

    private fun sheepStill(name: String, background: Color) {
        val side = 600
        val image = ImageBitmap(side, side)
        CanvasDrawScope().draw(Density(3f), LayoutDirection.Ltr, Canvas(image), Size(side.toFloat(), side.toFloat())) {
            drawRect(background)
            drawStillSheep(side.toFloat())
        }
        image.asAndroidBitmap().captureRoboImage(
            filePath = "$GoldenDir/$name.png",
            roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01f)),
        )
    }

    @Test
    fun sheepStaticLight() = sheepStill("sheep-static-light", Color(0xFFFFFBFF))

    @Test
    fun sheepStaticDark() = sheepStill("sheep-static-dark", Color(0xFF1C1B1F))

    @Test
    fun settingsLight() = capture("settings", ThemeMode.Light) { Settings() }

    @Test
    fun settingsDark() = capture("settings", ThemeMode.Dark) { Settings() }

    @Test
    fun throbberChoiceLight() = capture("settings-throbber", ThemeMode.Light) { ThrobberChoice() }

    @Test
    fun throbberChoiceDark() = capture("settings-throbber", ThemeMode.Dark) { ThrobberChoice() }

    @Test
    fun settingsPrivacyLight() = capture("settings-privacy", ThemeMode.Light) { PrivacyGroupSample() }

    @Test
    fun settingsPrivacyDark() = capture("settings-privacy", ThemeMode.Dark) { PrivacyGroupSample() }

    @Test
    fun loreEntryLight() = capture("lore-entry", ThemeMode.Light) { LoreEntrySample() }

    @Test
    fun loreEntryDark() = capture("lore-entry", ThemeMode.Dark) { LoreEntrySample() }

    @Test
    fun drawerLight() = capture("drawer", ThemeMode.Light) { Drawer() }

    @Test
    fun drawerDark() = capture("drawer", ThemeMode.Dark) { Drawer() }
}

@Composable
internal fun FeedCards(posts: List<PostCardUi> = listOf(samplePosts[0], sampleCardPosts[1])) {
    Column(Modifier.padding(HejtoSpacing.screenMargin), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.cardGap)) {
        for (post in posts) {
            HejtoPostCard(
                post = post,
                onClick = {},
                onLikeToggle = {},
                onTagClick = {},
                onLinkClick = {},
                onShare = {},
                onFavoriteToggle = {},
                onFollowToggle = {},
            )
        }
    }
}

@Composable
internal fun PostScreen() {
    val state = PostDetailUiState(
        slug = "ala-ma-kota",
        loadState = PostLoadState.Content,
        post = samplePostDetail,
        comments = CommentsUiState(items = sampleComments, fetch = CommentsFetch.Loaded, endReached = true),
    )
    PostDetailContent(
        state = state,
        commentArea = { CommentBar(state = CommentComposerUiState(), onDraftChange = {}, onSend = {}, onClearReply = {}, onRequireLogin = {}) },
        onReply = { _, _ -> },
        onScrollHandled = {},
        onBack = {},
        navigation = ContentNavigation.None,
        onLikeToggle = {},
        onFavoriteToggle = {},
        onFollowToggle = {},
        onCommentLikeToggle = { _, _ -> },
        onToggleCollapse = {},
        onOrderChange = {},
        onReveal = {},
        onRefresh = {},
        onRetry = {},
        onLoadMore = {},
        onResume = {},
    )
}

@Composable
internal fun Login(state: LoginUiState = LoginUiState()) {
    LoginContent(
        state = state,
        sessionExpired = false,
        password = remember { TextFieldState() },
        onUsernameChange = {},
        onRememberPasswordChange = {},
        onShowPasswordChange = {},
        onSubmit = {},
        onBrowseAsGuest = {},
    )
}

@Composable
internal fun Settings() {
    SettingsContent(
        state = SettingsUiState(
            local = LocalSettings(theme = ThemeChoice.Dark),
            accountName = "kasia",
            account = AccountPanel.Ready(AccountSettings(showNsfw = true, defaultSort = DefaultSort.Top7d)),
            passwordStored = true,
        ),
        version = AppVersion(name = "0.1.0", code = 1),
        actions = SettingsActions(),
    )
}

@Composable
internal fun ThrobberChoice() {
    Column(Modifier.padding(HejtoSpacing.l)) {
        ThrobberRow(local = LocalSettings(throbber = ThrobberStyle.Sheep), actions = SettingsActions())
    }
}

@Composable
internal fun PrivacyGroupSample() {
    val group = privacyGroup(SettingsGroupScope(SettingsUiState(), AppVersion(name = "0.1.0", code = 1), SettingsActions()))
    Column {
        HejtoSettingsHeader(stringResource(group.titleRes), infoNote = group.infoRes?.let { stringResource(it) })
        HejtoSettingsGroupSurface(content = group.content)
    }
}

@Composable
internal fun LoreEntrySample() {
    val entry = buildLoreLibrary(
        parseLoreGuide(
            """
            # Lore

            ## Pochodzenie

            ### Zanim ktoś cokolwiek wykopał

            Polski internet miał życie przed wykopywaniem. **Gadu-Gadu** ruszyło 15 sierpnia 2000 roku, Fotka 14 lutego 2001.

            **Informacja:** Według Wikipedii Gadu-Gadu było pierwszym komunikatorem użytym do publicznej rozmowy na orbicie.

            Źródło: Wikipedia. Status: potwierdzone w jednym źródle.
            """.trimIndent(),
        ),
    ).categories.single().entries.single()
    Column(Modifier.padding(HejtoSpacing.l)) { LoreEntryContent(entry, onLinkClick = {}) }
}

@Composable
internal fun Drawer() {
    MainDrawerSheet(selected = DrawerTarget.Search, counts = DrawerCounts(notifications = 3, messages = 120), onSelect = {})
}

@Composable
internal fun About() {
    AboutContent(
        version = AppVersion(name = "0.1.0", code = 1),
        onOpenLicences = {},
        onOpenPrivacyPolicy = {},
        onOpenSourceCode = {},
        onOpenHejto = {},
    )
}
