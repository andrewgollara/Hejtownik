package pl.hejtownik.android.screenshots

import android.app.Application
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.onRoot
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.hejtownik.android.ComposeTestRules
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import pl.hejtownik.android.feed.FeedItem
import pl.hejtownik.android.feed.FeedLoadState
import pl.hejtownik.android.feed.PostListState
import pl.hejtownik.android.feed.testPost
import pl.hejtownik.android.quests.QuestNotice
import pl.hejtownik.designsystem.component.HejtoPostCard
import pl.hejtownik.designsystem.component.samplePosts
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.android.quests.GiveMode
import pl.hejtownik.android.quests.GivePiorunyUiState
import pl.hejtownik.android.quests.QuestNow
import pl.hejtownik.android.quests.QuestsLoad
import pl.hejtownik.android.quests.QuestsUiState
import pl.hejtownik.android.quests.userQuest
import pl.hejtownik.android.ui.quests.GivePiorunyHeader
import pl.hejtownik.android.ui.quests.QuestsActions
import pl.hejtownik.android.ui.quests.QuestsContent
import pl.hejtownik.core.model.QuestStatus
import pl.hejtownik.core.repo.QuestProblem
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.ThemeMode
import java.time.ZoneId
import kotlin.time.Duration.Companion.hours

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class QuestsScreenshotTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose
    private val zone = ZoneId.of("Europe/Warsaw")

    private val running = userQuest(created = QuestNow - 5.hours, expires = QuestNow + 19.hours, progress = 12, threshold = 30)
    private val finished = userQuest(uuid = "q0", status = QuestStatus.Completed, created = QuestNow - 80.hours, expires = QuestNow - 56.hours, progress = 30, threshold = 30, name = "Skomentuj 5 wpisów", points = 50)
    private val missed = userQuest(uuid = "q-1", status = QuestStatus.Expired, created = QuestNow - 200.hours, expires = QuestNow - 176.hours, progress = 7, threshold = 20, name = "Napisz wpis", points = 20)

    private fun ready(vararg quests: pl.hejtownik.core.model.UserQuest, off: Boolean = false) =
        QuestsUiState(now = QuestNow, loggedIn = true, load = QuestsLoad.Ready, quests = quests.toList(), questsOff = off)

    private fun capture(name: String, content: @Composable () -> Unit) {
        var mode by mutableStateOf(ThemeMode.Light)
        compose.setContent { HejtownikTheme(themeMode = mode, dynamicColor = false) { Surface(Modifier.fillMaxSize()) { content() } } }
        for (each in listOf(ThemeMode.Light, ThemeMode.Dark)) {
            mode = each
            compose.waitForIdle()
            compose.onRoot().shoot("quests-$name-${if (each == ThemeMode.Dark) "dark" else "light"}")
        }
    }

    @Test
    fun running() = capture("running") { QuestsContent(ready(running, finished, missed), QuestsActions(), zone = zone) }

    @Test
    fun canStart() = capture("can-start") { QuestsContent(ready(finished.copy(createdAt = QuestNow - 30.hours, expiredAt = QuestNow - 6.hours), missed), QuestsActions(), zone = zone) }

    @Test
    fun waitingForTheGap() = capture("waiting") { QuestsContent(ready(finished.copy(createdAt = QuestNow - 2.hours, expiredAt = QuestNow + 22.hours)), QuestsActions(), zone = zone) }

    @Test
    fun noQuestsYet() = capture("empty") { QuestsContent(ready(), QuestsActions(), zone = zone) }

    @Test
    fun questsTurnedOff() = capture("off") { QuestsContent(ready(finished, off = true), QuestsActions(), zone = zone) }

    @Test
    fun guest() = capture("guest") { QuestsContent(QuestsUiState(now = QuestNow, loggedIn = false), QuestsActions(), zone = zone) }

    @Test
    fun failed() = capture("failed") { QuestsContent(QuestsUiState(now = QuestNow, loggedIn = true, load = QuestsLoad.Failed, problem = QuestProblem.Offline), QuestsActions(), zone = zone) }

    @Test
    fun confirmation() = capture("confirm") { QuestsContent(ready(finished.copy(createdAt = QuestNow - 30.hours, expiredAt = QuestNow - 6.hours)).copy(askingToStart = true), QuestsActions(), zone = zone) }

    @Test
    fun giveHeader() = capture("give-header") { GivePiorunyHeader(GivePiorunyUiState(loggedIn = true, mode = GiveMode.Hot, quest = running), onMode = {}) }

    @Test
    fun refreshFailedWithTheRetryInTheNotice() = capture("refresh-failed") {
        QuestsContent(ready(running, finished).copy(notice = QuestNotice.RefreshFailed(QuestProblem.Offline)), QuestsActions(), zone = zone)
    }

    @Test
    fun startRefusedWithTheServersWordsUnderOurs() = capture("start-refused") {
        QuestsContent(
            ready(finished.copy(createdAt = QuestNow - 30.hours, expiredAt = QuestNow - 6.hours)).copy(notice = QuestNotice.StartFailed(QuestProblem.NotNow("Masz już aktywne wyzwanie."))),
            QuestsActions(),
            zone = zone,
        )
    }

    @Test
    fun giveWithRows() = capture("give-rows") {
        val items = listOf(
            FeedItem("a", samplePosts[0].copy(liked = true, likeCount = 1000), testPost(slug = "a", authorName = "ola")),
            FeedItem("b", samplePosts[1].copy(liked = false, likeCount = 5), testPost(slug = "b", authorName = "ola")),
        )
        val state = GivePiorunyUiState(
            list = PostListState(items = items, loadState = FeedLoadState.Content, endReached = true),
            loggedIn = true,
            likedHere = setOf("a"),
            quest = running,
        )
        Column(Modifier.verticalScroll(rememberScrollState())) {
            GivePiorunyHeader(state, onMode = {})
            Column(Modifier.padding(HejtoSpacing.screenMargin), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.cardGap)) {
                for (item in state.shownList("kasia").items) {
                    HejtoPostCard(post = item.card, onClick = {}, onLikeToggle = {}, onTagClick = {}, onLinkClick = {})
                }
            }
        }
    }
}
