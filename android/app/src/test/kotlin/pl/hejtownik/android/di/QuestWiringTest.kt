package pl.hejtownik.android.di

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.Koin
import org.koin.dsl.koinApplication
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.hejtownik.android.route.FakeRoutePolicy
import pl.hejtownik.android.messages.notify.QuestNotificationAdapter
import pl.hejtownik.android.quests.reminder.DataStoreQuestReminderStore
import pl.hejtownik.android.quests.reminder.QuestNotifier
import pl.hejtownik.android.quests.reminder.QuestReminderCoordinator
import pl.hejtownik.android.quests.reminder.QuestReminderRunner
import pl.hejtownik.android.quests.reminder.QuestReminderScheduler
import pl.hejtownik.android.quests.reminder.QuestReminderStore
import pl.hejtownik.android.quests.reminder.WorkManagerQuestReminderScheduler
import pl.hejtownik.core.auth.SecretStore
import pl.hejtownik.core.repo.QuestRepository
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertSame

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class QuestWiringTest {

    private class FakeSecretStore : SecretStore {
        override suspend fun read(key: String): String? = null
        override suspend fun write(key: String, value: String) = Unit
        override suspend fun remove(key: String) = Unit
    }

    private fun startKoin(): Koin = koinApplication {
        androidContext(ApplicationProvider.getApplicationContext<Application>())
        modules(hejtownikModules(secretStore = FakeSecretStore(), route = FakeRoutePolicy(), userAgent = "Hejtownik/test (JVM)"))
    }.koin

    @Test
    fun theWorkersCollaboratorsAreInTheGraphAsTheRealClasses() {
        val koin = startKoin()
        try {
            assertIs<QuestReminderRunner>(koin.get<QuestReminderRunner>())
            assertIs<WorkManagerQuestReminderScheduler>(koin.get<QuestReminderScheduler>())
            assertIs<QuestNotificationAdapter>(koin.get<QuestNotifier>())
            assertIs<DataStoreQuestReminderStore>(koin.get<QuestReminderStore>())
            assertIs<QuestReminderCoordinator>(koin.get<QuestReminderCoordinator>())
        } finally {
            koin.close()
        }
    }

    @Test
    fun theChainSharesOneInstanceOfEachPart() {
        val koin = startKoin()
        try {
            assertSame(koin.get<QuestReminderRunner>(), koin.get<QuestReminderRunner>())
            assertSame(koin.get<QuestReminderScheduler>(), koin.get<QuestReminderScheduler>())
            assertSame(koin.get<QuestNotifier>(), koin.get<QuestNotifier>())
            assertSame(koin.get<QuestReminderStore>(), koin.get<QuestReminderStore>())
        } finally {
            koin.close()
        }
    }

    @Test
    fun theRepositoryIsBoundOnceAndItIsTheOneThatCanStart() {
        val koin = startKoin()
        try {
            val repository = koin.get<QuestRepository>()
            assertEquals("HejtoQuestRepository", repository::class.simpleName)
            assertSame(repository, koin.get<QuestRepository>())
        } finally {
            koin.close()
        }
    }
}
