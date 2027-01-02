package pl.hejtownik.android.automation

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import org.koin.android.ext.koin.androidContext
import org.koin.core.Koin
import org.koin.core.module.Module
import org.koin.core.qualifier.named
import org.koin.dsl.module
import org.koin.core.module.dsl.viewModel
import pl.hejtownik.android.di.APPLICATION_SCOPE
import pl.hejtownik.android.messages.ForegroundState
import pl.hejtownik.android.messages.NotificationPermission
import pl.hejtownik.android.messages.PollSession
import pl.hejtownik.android.messages.SystemNotificationPermission
import pl.hejtownik.android.settings.LocalSettingsStore
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.automation.HejtoQuestAutomationApi
import pl.hejtownik.core.automation.QuestAutomationApi
import pl.hejtownik.core.automation.QuestAutomationEngine
import pl.hejtownik.core.automation.QuestAutomationRunner
import pl.hejtownik.core.automation.QuestAutomationStore
import pl.hejtownik.core.repo.PostRepository
import pl.hejtownik.core.repo.QuestRepository
import pl.hejtownik.android.useractions.BlockedUsersStore
import java.time.ZoneId
import kotlin.random.Random
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds

fun questAutomationModules(): List<Module> = listOf(
    module {
        single { AutomationPrefsStore.of(androidContext()) }
        single { SharedPrefsAutomationStateStore.of(androidContext()) }
        single<QuestAutomationStore> { get<SharedPrefsAutomationStateStore>() }

        single<QuestAutomationApi> {
            val sessions = get<SessionManager>()
            val blocked = get<BlockedUsersStore>()
            HejtoQuestAutomationApi(
                get<PostRepository>(),
                get<QuestRepository>(),
                ownName = { (sessions.state.value as? SessionState.LoggedIn)?.username },
                blocked = blocked::isBlocked,
                blocksLoaded = { blocked.fullyLoaded.value },
            )
        }
        single<StateFlow<Boolean>>(named(ELITE_UNLOCKED)) {
            get<LocalSettingsStore>().settings.map { it.elite.unlocked }.stateIn(get<CoroutineScope>(named(APPLICATION_SCOPE)), SharingStarted.Eagerly, get<LocalSettingsStore>().settings.value.elite.unlocked)
        }
        single {
            val prefs = get<AutomationPrefsStore>()
            val unlocked = get<StateFlow<Boolean>>(named(ELITE_UNLOCKED))
            val session = get<PollSession>()
            QuestAutomationEngine(
                api = get(),
                store = get(),
                settings = { prefs.state.value.settings(unlocked.value) },
                account = { session.loggedInUser() },
                route = get(),
                clock = Clock.System,
                random = Random.Default,
                utcOffset = { at -> ZoneId.systemDefault().rules.getOffset(java.time.Instant.ofEpochMilli(at.toEpochMilliseconds())).totalSeconds.seconds },
            )
        }
        single { QuestAutomationRunner(get(), Clock.System) }
        single<AutomationScheduler> { WorkManagerAutomationScheduler(androidContext()) }
        single<AutomationNotifier> { NotificationAutomationNotifier(androidContext(), get()) }
        single {
            QuestAutomationController(
                engine = get(),
                runner = get(),
                prefs = get(),
                eliteUnlocked = get(named(ELITE_UNLOCKED)),
                sessions = get<SessionManager>().state,
                foreground = get<ForegroundState>().foreground,
                scheduler = get(),
                notifier = get(),
                notificationsAllowed = { SystemNotificationPermission(androidContext()).allowed() },
                route = get(),
                scope = get(named(APPLICATION_SCOPE)),
            )
        }
        viewModel {
            QuestAutomationViewModel(
                prefs = get(),
                state = get<SharedPrefsAutomationStateStore>().state,
                controller = get<QuestAutomationController>(),
                eliteUnlocked = get(named(ELITE_UNLOCKED)),
            )
        }
    },
)

internal const val ELITE_UNLOCKED = "questAutomationEliteUnlocked"

fun startQuestAutomation(koin: Koin) {
    koin.get<QuestAutomationController>().start()
}

fun questAutomationAvailable(): Boolean = true
