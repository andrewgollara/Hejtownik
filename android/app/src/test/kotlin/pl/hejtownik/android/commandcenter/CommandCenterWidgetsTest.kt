package pl.hejtownik.android.commandcenter

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.android.commandcenter.CommandCenterWidgetFixtures.liveComment
import pl.hejtownik.android.moderation.ContentModerationViewModel
import pl.hejtownik.android.nav.ContentNavigation
import pl.hejtownik.android.profile.toViewerAccount
import pl.hejtownik.android.ui.moderation.rememberCommandCenterLinks
import pl.hejtownik.core.model.Account
import pl.hejtownik.android.commandcenter.CommandCenterWidgetFixtures.livePost
import pl.hejtownik.android.ui.commandcenter.CommandCenterLinks
import pl.hejtownik.android.ui.commandcenter.ModerateRequest
import pl.hejtownik.android.ui.commandcenter.NewContentStreamWidget
import pl.hejtownik.android.ui.commandcenter.ReportQueueWidget
import pl.hejtownik.core.livewatch.FailureKind
import pl.hejtownik.core.livewatch.LivePhase
import pl.hejtownik.core.livewatch.SourceAvailability
import pl.hejtownik.core.livewatch.source.LiveComment
import pl.hejtownik.core.livewatch.source.LivePost
import pl.hejtownik.core.livewatch.source.ReportsState
import pl.hejtownik.core.livewatch.source.StreamState
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w360dp-h900dp-xxhdpi")
class CommandCenterWidgetsTest {
    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose: ComposeContentTestRule get() = rules.compose

    private val now = Instant.fromEpochMilliseconds(1_800_000_000_000L)

    private val rowSentence = SemanticsMatcher("a stream row") { node ->
        node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { " temu: " in it } == true
    }

    private fun streamTexts(): List<String> = compose.onAllNodes(rowSentence).fetchSemanticsNodes().map { it.config[SemanticsProperties.ContentDescription].first() }

    @Test
    fun aQueueRowIsOneSentenceAndATapOpensItsGroup() {
        var opened: Pair<String, String>? = null
        compose.setContent {
            HejtownikTheme(dynamicColor = false) {
                ReportQueueWidget(
                    reports = CommandCenterWidgetFixtures.queue(now),
                    source = healthySource(now),
                    phase = LivePhase.Running,
                    now = now,
                    links = CommandCenterLinks(openReportGroup = { t, i -> opened = t to i }),
                    onRetry = {},
                )
            }
        }
        val row = compose.onNodeWithContentDescription("Powody: Nękanie i agresja: 2", substring = true)
        row.assertHasClickAction()
        val sentence = row.fetchSemanticsNode().config[SemanticsProperties.ContentDescription].first()
        assertTrue("Wpis, 2 zgłoszenia" in sentence, sentence)
        assertTrue("Czeka 20 minut" in sentence, sentence)
        assertTrue("Bot: uwzględnić, 91%, zgodnie z głównym powodem" in sentence, sentence)
        row.performClick()
        assertEquals("post" to "wpis-r1", opened)
    }

    @Test
    fun theAutomoderatorAndADisagreeingBotAreSaidInWords() {
        compose.setContent {
            HejtownikTheme(dynamicColor = false) {
                ReportQueueWidget(CommandCenterWidgetFixtures.queue(now), healthySource(now), LivePhase.Running, now, CommandCenterLinks.None, {})
            }
        }
        val sentence = compose.onNodeWithContentDescription("Komentarz, 1 zgłoszenie", substring = true).fetchSemanticsNode().config[SemanticsProperties.ContentDescription].first()
        assertTrue("Bot: odrzucić, 64%, wbrew głównemu powodowi" in sentence, sentence)
        assertTrue("AutoModeratora" in sentence, sentence)
    }

    @Test
    fun allReportsOpensTheFullQueueAndOnlyFiveGroupsShow() {
        var all = 0
        compose.setContent {
            HejtownikTheme(dynamicColor = false) {
                ReportQueueWidget(CommandCenterWidgetFixtures.queue(now), healthySource(now), LivePhase.Running, now, CommandCenterLinks(openAllReports = { all++ }), {})
            }
        }
        compose.onNodeWithContentDescription("Wszystkie zgłoszenia, otwiera pełną kolejkę").performClick()
        assertEquals(1, all)
        assertEquals(5, compose.onAllNodes(hasContentDescription("Powody:", substring = true)).fetchSemanticsNodes().size)
        compose.onNodeWithText("Jeszcze 1 innych treści w kolejce").assertIsDisplayed()
    }

    @Test
    fun anEmptyQueueIsCalmAndAFailedFirstReadOffersARetry() {
        var state by mutableStateOf(ReportsState(total = 0, updatedAt = now))
        var source by mutableStateOf(healthySource(now))
        var retries = 0
        compose.setContent {
            HejtownikTheme(dynamicColor = false) {
                ReportQueueWidget(state, source, LivePhase.Running, now, CommandCenterLinks.None, { retries++ })
            }
        }
        compose.onNodeWithText("Spokojnie. Brak zgłoszeń.").assertIsDisplayed()
        state = ReportsState()
        source = healthySource(now, last = null, failures = 2, failure = FailureKind.Offline)
        compose.onNodeWithContentDescription("Kolejka zgłoszeń. Nie udało się pobrać: brak połączenia", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Ponów").performClick()
        assertEquals(1, retries)
    }

    @Test
    fun aQueueThatHasNotAnsweredYetIsASkeleton() {
        compose.setContent {
            HejtownikTheme(dynamicColor = false) {
                ReportQueueWidget(ReportsState(), healthySource(now, last = null), LivePhase.Running, now, CommandCenterLinks.None, {})
            }
        }
        compose.onNodeWithContentDescription("Ładowanie kolejki zgłoszeń").assertIsDisplayed()
    }

    @Test
    fun aStaleQueueKeepsItsRowsAndSaysHowOld() {
        compose.setContent {
            HejtownikTheme(dynamicColor = false) {
                ReportQueueWidget(CommandCenterWidgetFixtures.queue(now), healthySource(now, last = 3.minutes, failures = 1, failure = FailureKind.ServerError), LivePhase.Running, now, CommandCenterLinks.None, {})
            }
        }
        compose.onNodeWithText("dane sprzed 3 min").assertIsDisplayed()
        assertEquals(5, compose.onAllNodes(hasContentDescription("Powody:", substring = true)).fetchSemanticsNodes().size)
    }

    @Test
    fun aRefusedReportsSourceDrawsNoWidget() {
        compose.setContent {
            HejtownikTheme(dynamicColor = false) {
                ReportQueueWidget(CommandCenterWidgetFixtures.queue(now), healthySource(now, availability = SourceAvailability.Hidden), LivePhase.Running, now, CommandCenterLinks.None, {})
            }
        }
        compose.onNodeWithText("Kolejka zgłoszeń").assertDoesNotExist()
    }

    private fun stream(
        posts: StreamState<LivePost>,
        comments: StreamState<LiveComment>,
        links: CommandCenterLinks = CommandCenterLinks.None,
        postsAvailability: SourceAvailability = SourceAvailability.Active,
        commentsAvailability: SourceAvailability = SourceAvailability.Active,
    ): @androidx.compose.runtime.Composable () -> Unit = {
        HejtownikTheme(dynamicColor = false) {
            NewContentStreamWidget(
                posts = posts,
                comments = comments,
                postsSource = healthySource(now, availability = postsAvailability),
                commentsSource = healthySource(now, availability = commentsAvailability),
                phase = LivePhase.Running,
                now = now,
                links = links,
                onRetry = {},
            )
        }
    }

    @Test
    fun aStreamRowIsOneSentenceWithItsFlagsAndTapsOpenPostAndComment() {
        var post: String? = null
        var comment: Pair<String, String>? = null
        compose.setContent(
            stream(
                CommandCenterWidgetFixtures.posts(now),
                CommandCenterWidgetFixtures.comments(now),
                CommandCenterLinks(openPost = { post = it }, openComment = { s, c -> comment = s to c }),
            ),
        )
        val first = compose.onNodeWithContentDescription("Wpis od autor_a, krócej niż minutę temu", substring = true)
        val sentence = first.fetchSemanticsNode().config[SemanticsProperties.ContentDescription].first()
        assertTrue("krócej niż minutę temu: Wpis testowy p1." in sentence, sentence)
        assertTrue("Flagi: 2 zgłoszenia, Wulgarne." in sentence, sentence)
        first.performClick()
        assertEquals("wpis-p1", post)
        compose.onNodeWithContentDescription("Komentarz od autor_b, krócej niż minutę temu", substring = true).performClick()
        assertEquals("wpis-p1" to "c1", comment)
    }

    @Test
    fun moderujIsOfferedOnlyWhereTheExistingSheetHasSomethingAndOnlyOpensIt() {
        val asked = mutableListOf<ModerateRequest>()
        compose.setContent(
            stream(
                CommandCenterWidgetFixtures.posts(now),
                CommandCenterWidgetFixtures.comments(now),
                CommandCenterLinks(canModerate = { !it.isComment }, moderate = { asked += it }),
            ),
        )
        assertEquals(4, compose.onAllNodes(hasContentDescription("Moderuj wpis")).fetchSemanticsNodes().size)
        assertEquals(0, compose.onAllNodes(hasContentDescription("Moderuj komentarz")).fetchSemanticsNodes().size)
        compose.onAllNodes(hasContentDescription("Moderuj wpis"))[0].performClick()
        assertEquals(ModerateRequest(isComment = false, id = "wpis-p1", postSlug = "wpis-p1", author = "autor_a", deleted = false), asked.single())
    }

    @Test
    fun aCommentWithoutItsPostCannotBeOpenedOrModerated() {
        val asked = mutableListOf<ModerateRequest>()
        val onlyOrphan = StreamState(items = listOf(liveComment("c9", now - 1.minutes, postSlug = null)), updatedAt = now, revision = 1)
        compose.setContent(stream(StreamState(updatedAt = now), onlyOrphan, CommandCenterLinks(canModerate = { true }, moderate = { asked += it })))
        assertEquals(0, compose.onAllNodes(hasContentDescription("Moderuj komentarz")).fetchSemanticsNodes().size)
        assertTrue(asked.isEmpty())
    }

    @Test
    fun bothStreamsRefusedHidesTheWidgetAndOneRefusedSaysSo() {
        compose.setContent(
            stream(
                CommandCenterWidgetFixtures.posts(now),
                CommandCenterWidgetFixtures.comments(now),
                postsAvailability = SourceAvailability.Hidden,
                commentsAvailability = SourceAvailability.Hidden,
            ),
        )
        compose.onNodeWithText("Nowa treść").assertDoesNotExist()
    }

    @Test
    fun aRefusedCommentsSourceDegradesToPostsWithANote() {
        compose.setContent(stream(CommandCenterWidgetFixtures.posts(now), CommandCenterWidgetFixtures.comments(now), commentsAvailability = SourceAvailability.Hidden))
        compose.onNodeWithText("Komentarze niedostępne").assertIsDisplayed()
        assertTrue(streamTexts().all { it.startsWith("Wpis") }, streamTexts().toString())
        assertEquals(4, streamTexts().size)
    }

    @Test
    fun aQuietPortalSaysSoOnlyAfterBothStreamsAnswered() {
        compose.setContent(stream(StreamState(updatedAt = now), StreamState(updatedAt = now)))
        compose.onNodeWithText("Cisza na portalu").assertIsDisplayed()
    }

    @Test
    fun newItemsWaitBehindThePillAndTheListUnderTheThumbDoesNotMove() {
        var posts by mutableStateOf(CommandCenterWidgetFixtures.posts(now))
        compose.setContent(
            {
                HejtownikTheme(dynamicColor = false) {
                    NewContentStreamWidget(posts, CommandCenterWidgetFixtures.comments(now), healthySource(now), healthySource(now), LivePhase.Running, now, CommandCenterLinks.None, {})
                }
            },
        )
        val before = streamTexts()
        assertEquals(8, before.size)
        for (step in 1..40) {
            posts = StreamState(
                items = List(step) { livePost("n$it", now + (it + 1).seconds, title = "Nowy $it") } + CommandCenterWidgetFixtures.posts(now).items,
                updatedAt = now,
                revision = step.toLong() + 1,
            )
            compose.waitForIdle()
            assertEquals(before, streamTexts(), "step $step")
        }
        compose.onNodeWithText("40 nowych", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("40 nowych", useUnmergedTree = true).performClick()
        compose.waitForIdle()
        assertTrue(streamTexts().first().contains("Nowy 39"), streamTexts().first())
        compose.onNodeWithText("nowych", substring = true, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun theFilterChipsNarrowTheListAndAFlaggedFilterWithNothingSaysSo() {
        compose.setContent(stream(CommandCenterWidgetFixtures.posts(now), CommandCenterWidgetFixtures.comments(now)))
        compose.onNodeWithText("Komentarze").performClick()
        compose.waitForIdle()
        assertTrue(streamTexts().all { it.startsWith("Wpis") })
        compose.onNodeWithText("Komentarze").performClick()
        compose.onNodeWithText("Wpisy").performClick()
        compose.waitForIdle()
        assertTrue(streamTexts().all { it.startsWith("Komentarz") })
        compose.onNodeWithText("Wpisy").performClick()
        compose.onNodeWithText("Z flagą").performClick()
        compose.waitForIdle()
        assertTrue(streamTexts().all { "Flagi:" in it })
        assertEquals(5, streamTexts().size)
    }

    @Test
    fun aStaleStreamKeepsItsRowsAndSaysHowOld() {
        compose.setContent {
            HejtownikTheme(dynamicColor = false) {
                NewContentStreamWidget(
                    CommandCenterWidgetFixtures.posts(now), CommandCenterWidgetFixtures.comments(now),
                    healthySource(now, last = 3.minutes, failures = 1, failure = FailureKind.ServerError),
                    healthySource(now, last = 3.minutes, failures = 1, failure = FailureKind.ServerError),
                    LivePhase.Running, now, CommandCenterLinks.None, {},
                )
            }
        }
        compose.onNodeWithText("dane sprzed 3 min").assertIsDisplayed()
        assertEquals(8, streamTexts().size)
    }

    @Test
    fun aStreamThatNeverAnsweredIsAnErrorWithARetry() {
        compose.setContent {
            HejtownikTheme(dynamicColor = false) {
                NewContentStreamWidget(
                    StreamState(), StreamState(),
                    healthySource(now, last = null, failures = 1, failure = FailureKind.Offline),
                    healthySource(now, last = null, failures = 1, failure = FailureKind.Offline),
                    LivePhase.Running, now, CommandCenterLinks.None, {},
                )
            }
        }
        compose.onNodeWithText("Ponów").assertIsDisplayed()
    }

    @Test
    fun aStreamStillLoadingIsASkeleton() {
        compose.setContent {
            HejtownikTheme(dynamicColor = false) {
                NewContentStreamWidget(StreamState(), StreamState(), healthySource(now, last = null), healthySource(now, last = null), LivePhase.Running, now, CommandCenterLinks.None, {})
            }
        }
        compose.onNodeWithContentDescription("Ładowanie nowej treści").assertIsDisplayed()
    }

    @Test
    fun moderujFollowsTheRoleWhileTheRowsStayOnScreen() {
        val viewer = ViewerStore().also { it.setAccount(Account(username = "who", roles = listOf("ROLE_MODERATOR_1")).toViewerAccount()) }
        val moderation = ContentModerationViewModel(viewer = viewer, writesEnabled = true)
        compose.setContent {
            HejtownikTheme(dynamicColor = false) {
                val links = rememberCommandCenterLinks(ContentNavigation.None, {}, { _, _ -> }, moderation)
                NewContentStreamWidget(
                    CommandCenterWidgetFixtures.posts(now), CommandCenterWidgetFixtures.comments(now), healthySource(now), healthySource(now),
                    LivePhase.Running, now, links, {},
                )
            }
        }
        compose.waitForIdle()
        assertTrue(compose.onAllNodes(hasContentDescription("Moderuj wpis")).fetchSemanticsNodes().isNotEmpty(), "a moderator is offered the sheet")
        viewer.revokeModerator()
        compose.waitForIdle()
        assertEquals(0, compose.onAllNodes(hasContentDescription("Moderuj wpis")).fetchSemanticsNodes().size)
        assertEquals(0, compose.onAllNodes(hasContentDescription("Moderuj komentarz")).fetchSemanticsNodes().size)
        assertEquals(8, streamTexts().size, "the rows stay")
    }

    @Test
    fun aSpokenRowIsNotLongerThanItsVisibleText() {
        val long = livePost("long", now - 1.minutes, title = "z".repeat(400))
        compose.setContent(stream(StreamState(items = listOf(long), updatedAt = now, revision = 1), StreamState(updatedAt = now)))
        val sentence = streamTexts().single()
        assertTrue(sentence.length < 200, "${sentence.length}")
        assertTrue("…" in sentence)
    }
}
