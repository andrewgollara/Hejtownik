package pl.hejtownik.android.ui.reactions

import android.app.Application
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.test.onNodeWithText
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.koin.compose.KoinApplication
import org.koin.core.context.stopKoin
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.android.nav.ReactionTarget
import pl.hejtownik.android.reactions.ReactionsViewModel
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.Embedded
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.model.UserSummary
import pl.hejtownik.core.repo.Reaction
import pl.hejtownik.core.repo.ReactionRepository
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class ReactionsSheetStableHeightTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    @After
    fun stopTheKoin() = stopKoin()

    private class Gated(private val people: Int) : ReactionRepository {
        val gate = CompletableDeferred<Unit>()

        override suspend fun postReactions(slug: String, page: Int): ApiResult<Page<Reaction>> {
            gate.await()
            val items = (1..people).map { Reaction(UserSummary(username = "person_$it")) }
            return ApiResult.Ok(Page(1, 20, people, 1, Embedded(items)))
        }

        override suspend fun commentReactions(slug: String, commentUuid: String, page: Int): ApiResult<Page<Reaction>> = postReactions(slug, page)
    }

    private fun titleTop(): Float =
        compose.onNodeWithText("Kto piorunuje").fetchSemanticsNode().positionInRoot.let { it.y }

    private fun openAndLoad(people: Int): Pair<Float, Float> {
        val repo = Gated(people)
        compose.setContent {
            KoinApplication(application = { modules(module { viewModel { params -> ReactionsViewModel(params.get(), repo) } }) }) {
                HejtownikTheme { ReactionsSheet(target = ReactionTarget.Post("a-post"), onDismiss = {}, onOpenProfile = {}) }
            }
        }
        compose.waitForIdle()
        val loading = titleTop()
        repo.gate.complete(Unit)
        compose.waitForIdle()
        return loading to titleTop()
    }

    @Test
    fun aLongListDoesNotMoveTheSheetWhenItArrives() {
        val (loading, loaded) = openAndLoad(people = 40)
        assertEquals(loading, loaded, "the title moved from $loading to $loaded")
    }

    @Test
    fun aShortListDoesNotMoveTheSheetWhenItArrives() {
        val (loading, loaded) = openAndLoad(people = 2)
        assertEquals(loading, loaded, "the title moved from $loading to $loaded")
    }
}
