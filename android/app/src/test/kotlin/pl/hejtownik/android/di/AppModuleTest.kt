package pl.hejtownik.android.di

import androidx.lifecycle.SavedStateHandle
import io.ktor.client.HttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.koin.core.parameter.parametersOf
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import pl.hejtownik.android.feed.FeedStrings
import pl.hejtownik.android.feed.FeedView
import pl.hejtownik.android.feed.FeedViewModel
import pl.hejtownik.android.feed.SavedPostsViewModel
import pl.hejtownik.android.feed.TestFeedStrings
import pl.hejtownik.android.interact.InteractionRunner
import pl.hejtownik.android.interact.PostInteractions
import pl.hejtownik.android.interact.PostStateStore
import pl.hejtownik.android.interact.SnackbarController
import pl.hejtownik.android.login.LoginUiState
import pl.hejtownik.android.login.LoginViewModel
import pl.hejtownik.android.notifications.UnreadBadgeViewModel
import pl.hejtownik.android.route.FakeRoutePolicy
import pl.hejtownik.android.notifications.UnreadNotificationsStore
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.android.search.MemorySearchHistory
import pl.hejtownik.android.search.SearchHistoryStore
import pl.hejtownik.android.search.SearchViewModel
import pl.hejtownik.android.settings.InMemoryLocalSettings
import pl.hejtownik.android.settings.LocalSettingsStore
import pl.hejtownik.android.settings.SettingsViewModel
import pl.hejtownik.core.auth.SecretStore
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.repo.AccountSettingsRepository
import pl.hejtownik.core.repo.NotificationRepository
import pl.hejtownik.core.repo.PostRepository
import pl.hejtownik.core.repo.TagRepository
import pl.hejtownik.core.repo.UserRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class AppModuleTest {

    private class FakeSecretStore : SecretStore {
        override suspend fun read(key: String): String? = null
        override suspend fun write(key: String, value: String) = Unit
        override suspend fun remove(key: String) = Unit
    }

    private fun koin() = koinApplication {
        modules(hejtownikModules(secretStore = FakeSecretStore(), route = FakeRoutePolicy(), userAgent = "Hejtownik/test (JVM)"))
    }.koin

    private fun koinWithTestStrings() = koinApplication {
        modules(
            hejtownikModules(secretStore = FakeSecretStore(), route = FakeRoutePolicy(), userAgent = "Hejtownik/test (JVM)") +

                module {
                    single<FeedStrings> { TestFeedStrings }
                    single<LocalSettingsStore> { InMemoryLocalSettings() }
                    single<pl.hejtownik.android.mute.MuteListStore> { pl.hejtownik.android.mute.MemoryMuteList() }
                },
        )
    }.koin

    @Test
    fun theGraphResolvesTheSessionManagerAndEveryContentRepository() {
        val koin = koin()
        try {
            koin.get<SessionManager>()
            koin.get<PostRepository>()
            koin.get<UserRepository>()
            koin.get<TagRepository>()
            koin.get<NotificationRepository>()
            koin.get<AccountSettingsRepository>()
        } finally {
            koin.close()
        }
    }

    @Test
    fun theLoginViewModelGetsTheSessionManagerAndASavedStateHandle() {


        Dispatchers.setMain(UnconfinedTestDispatcher())
        val koin = koin()
        try {
            val viewModel = koin.get<LoginViewModel> { parametersOf(SavedStateHandle()) }
            assertEquals(LoginUiState(), viewModel.state.value)
        } finally {
            koin.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun theFeedViewModelGetsItsRepositoryTheSessionTheInteractionLayerTheStringsAndASavedStateHandle() {


        Dispatchers.setMain(StandardTestDispatcher())
        val koin = koinWithTestStrings()
        try {
            val viewModel = koin.get<FeedViewModel> { parametersOf(SavedStateHandle()) }
            assertEquals(FeedView.Default, viewModel.state.value.view)
            assertFalse(viewModel.state.value.loggedIn, "nobody has logged in")
        } finally {
            koin.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun theSavedPostsViewModelGetsTheSameCollaboratorsAsTheFeedsAndIsAskedForNothingWithoutASession() {
        Dispatchers.setMain(StandardTestDispatcher())
        val koin = koinWithTestStrings()
        try {
            val viewModel = koin.get<SavedPostsViewModel> { parametersOf(SavedStateHandle()) }
            assertFalse(viewModel.state.value.loggedIn, "nobody has logged in")
            assertTrue(viewModel.state.value.loginRequired)
        } finally {
            koin.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun theSearchViewModelIsBuiltFromTheAppsGraphAndAsksForNothingWithoutAQuery() {
        Dispatchers.setMain(StandardTestDispatcher())
        val koin = koinApplication {
            modules(
                hejtownikModules(secretStore = FakeSecretStore(), route = FakeRoutePolicy(), userAgent = "Hejtownik/test (JVM)") +
                    module {
                        single<FeedStrings> { TestFeedStrings }
                        single<LocalSettingsStore> { InMemoryLocalSettings() }

                        single<SearchHistoryStore> { MemorySearchHistory() }
                    },
            )
        }.koin
        try {
            val viewModel = koin.get<SearchViewModel> { parametersOf(SavedStateHandle()) }
            assertFalse(viewModel.state.value.hasQuery)
        } finally {
            koin.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun theInteractionLayerIsOneInstanceWithOneStoreAndOneSnackbarQueue() {

        Dispatchers.setMain(UnconfinedTestDispatcher())
        val koin = koin()
        try {
            val interactions = koin.get<PostInteractions>()
            assertSame(interactions, koin.get<PostInteractions>())
            assertSame(koin.get<PostStateStore>(), interactions.store)
            assertSame(koin.get<SnackbarController>(), koin.get<SnackbarController>())
        } finally {
            koin.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun followAndBlockShareOneRunnerAndTheBadgeAndTheListShareOneUnreadStore() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val koin = koin()
        try {
            assertSame(koin.get<InteractionRunner>(), koin.get<InteractionRunner>())
            assertSame(koin.get<UnreadNotificationsStore>(), koin.get<UnreadNotificationsStore>())

            assertSame(koin.get<ViewerStore>(), koin.get<ViewerStore>())

            val badge = koin.get<UnreadBadgeViewModel>()
            assertSame(koin.get<UnreadNotificationsStore>().count, badge.count)
        } finally {
            koin.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun theSettingsScreenGetsTheSharedRunnerAndOneLocalSettingsStore() {

        Dispatchers.setMain(UnconfinedTestDispatcher())
        val store = InMemoryLocalSettings()
        val koin = koinApplication {
            modules(
                hejtownikModules(secretStore = FakeSecretStore(), route = FakeRoutePolicy(), userAgent = "Hejtownik/test (JVM)") + module {
                    single<LocalSettingsStore> { store }
                    single<pl.hejtownik.android.tinder.TinderStore> { pl.hejtownik.android.tinder.MemoryTinderStore() }
                    single<pl.hejtownik.android.tinder.WordCacheStore> { pl.hejtownik.android.tinder.MemoryWordCacheStore() }
                    single<pl.hejtownik.android.stats.StatsPairingStore> { pl.hejtownik.android.stats.MemoryStatsPairingStore() }
                    single<pl.hejtownik.core.stats.StatsLimitsStore> { pl.hejtownik.core.stats.MemoryStatsLimitsStore() }
                },
            )
        }.koin
        try {
            val viewModel = koin.get<SettingsViewModel>()
            assertEquals(store.settings.value, viewModel.state.value.local)
            assertSame(koin.get<LocalSettingsStore>(), koin.get<LocalSettingsStore>())
        } finally {
            koin.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun coresClientIsTheOnlyHttpClientKoinKnows() {


        val koin = koin()
        try {
            assertEquals(1, koin.getAll<HttpClient>().size)
            assertSame(koin.get<HttpClient>(), koin.get<HttpClient>(), "core's client is one shared instance")
        } finally {
            koin.close()
        }
    }
}
