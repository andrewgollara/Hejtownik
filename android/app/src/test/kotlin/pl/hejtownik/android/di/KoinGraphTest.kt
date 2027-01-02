package pl.hejtownik.android.di

import android.app.Application
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.Koin
import org.koin.core.annotation.KoinInternalApi
import org.koin.core.parameter.ParametersDefinition
import org.koin.core.parameter.parametersOf
import org.koin.dsl.koinApplication
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.hejtownik.android.newpost.ComposePostViewModel
import pl.hejtownik.android.profile.ProfileTarget
import pl.hejtownik.android.share.SharedPostInbox
import pl.hejtownik.android.share.SharedPostToken
import pl.hejtownik.android.standing.RecordsKind
import pl.hejtownik.android.route.FakeRoutePolicy
import pl.hejtownik.core.auth.SecretStore
import pl.hejtownik.core.share.SharedPost
import kotlin.reflect.KClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue


@OptIn(ExperimentalCoroutinesApi::class, KoinInternalApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class KoinGraphTest {

    private class FakeSecretStore : SecretStore {
        override suspend fun read(key: String): String? = null
        override suspend fun write(key: String, value: String) = Unit
        override suspend fun remove(key: String) = Unit
    }

    @Before
    fun mainThatNeverRuns() = Dispatchers.setMain(StandardTestDispatcher())

    @After
    fun restoreMain() = Dispatchers.resetMain()

    private fun startKoin(): Koin = koinApplication {
        androidContext(ApplicationProvider.getApplicationContext<Application>())
        modules(hejtownikModules(secretStore = FakeSecretStore(), route = FakeRoutePolicy(), userAgent = "Hejtownik/test (JVM)"))
    }.koin

    private fun Koin.primaryTypes(): List<KClass<*>> = instanceRegistry.instances.values.map { it.beanDefinition.primaryType }.distinct()

    private fun parametersFor(type: KClass<*>): ParametersDefinition = {
        when (type.simpleName) {
            "ReportGroupViewModel" -> parametersOf("post", "id-1", SavedStateHandle())
            "AccountRecordsViewModel" -> parametersOf(RecordsKind.Warnings, SavedStateHandle())
            "ProfileViewModel" -> parametersOf(SavedStateHandle(), ProfileTarget.Own)
            "CommentComposerViewModel", "PostDetailViewModel", "SimilarPostsViewModel" -> parametersOf(SavedStateHandle(), "a-slug")
            "ReactionsViewModel" -> parametersOf(SavedStateHandle(), pl.hejtownik.android.nav.ReactionTarget.Post("a-slug"))
            "SummonViewModel" -> parametersOf(SavedStateHandle(), pl.hejtownik.android.summon.SummonRequest("a-slug", "autor", null))
            "TagViewModel" -> parametersOf(SavedStateHandle(), "krakow")
            "CommunityPageViewModel" -> parametersOf("hydepark")
            "CommunityPostsViewModel" -> parametersOf(SavedStateHandle(), "hydepark")
            "ConversationViewModel" -> parametersOf(SavedStateHandle(), "00000000-0000-0000-0000-000000000001")
            "StatsRankingViewModel" -> parametersOf("rowerowyrownik")
            "StatsUserViewModel" -> parametersOf("kasia")
            "StartConversationViewModel" -> parametersOf(SavedStateHandle(), "someone")
            else -> parametersOf(SavedStateHandle())
        }
    }

    @Test
    fun everyViewModelOfTheGraphIsResolvedWithItsRealCollaborators() {
        val koin = startKoin()
        try {
            val viewModels = koin.primaryTypes().filter { ViewModel::class.java.isAssignableFrom(it.java) }

            assertTrue(viewModels.size >= 25, "expected the app's many view models in the graph, found ${viewModels.size}: $viewModels")
            for (type in viewModels) {
                val viewModel = koin.get<Any>(type, null, parametersFor(type))
                assertNotNull(viewModel, "${type.simpleName} resolved to null")
                assertEquals(type, viewModel::class, "${type.simpleName} resolved to another class")
            }
        } finally {
            koin.close()
        }
    }

    @Test
    fun everyStringsClassOfTheGraphIsResolvedFromTheRealResources() {
        val koin = startKoin()
        try {
            val strings = koin.primaryTypes().filter { it.simpleName.orEmpty().endsWith("Strings") }
            val names = strings.map { it.simpleName }.toSet()
            for (expected in listOf("FeedStrings", "NotificationStrings", "MessageStrings", "NotifyStrings")) {
                assertTrue(expected in names, "$expected must be bound in the graph (found $names)")
            }
            for (type in strings) assertNotNull(koin.get<Any>(type), "${type.simpleName} resolved to null")
        } finally {
            koin.close()
        }
    }

    @Test
    fun aShareTokenGivesTheEditorTheSharedTextFromTheInbox() {
        val koin = startKoin()
        try {
            val inbox = koin.get<SharedPostInbox>()
            inbox.offer(SharedPost.Text("Ala ma kota"))
            val token = inbox.pending.value!!.token
            val editor = koin.get<ComposePostViewModel>(parameters = { parametersOf(SavedStateHandle(), SharedPostToken(token)) })
            assertEquals("Ala ma kota", editor.state.value.text)
            assertNull(inbox.pending.value, "taken once")
        } finally {
            koin.close()
        }
    }
}
