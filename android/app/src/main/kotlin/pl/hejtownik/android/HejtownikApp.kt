package pl.hejtownik.android

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidLogger
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.logger.Level
import pl.hejtownik.android.di.debugModules
import pl.hejtownik.android.di.hejtownikModules
import pl.hejtownik.android.automation.startQuestAutomation
import pl.hejtownik.android.messages.ForegroundState
import pl.hejtownik.android.messages.MessagingCoordinator
import pl.hejtownik.android.quests.reminder.QuestReminderCoordinator
import pl.hejtownik.android.quests.widget.QuestWidgetCoordinator
import pl.hejtownik.android.messages.notify.NotificationChannels
import pl.hejtownik.android.image.HttpsOnlyImageInterceptor
import pl.hejtownik.android.image.liveAnimationInputs
import pl.hejtownik.android.image.createImageHttpClient
import pl.hejtownik.android.image.newAppImageLoader
import pl.hejtownik.android.image.routedImageEngine
import pl.hejtownik.android.image.IMAGE_MAX_BYTES
import pl.hejtownik.android.route.RouteModeStore
import pl.hejtownik.android.route.RouteSwitcher
import pl.hejtownik.android.route.TorModuleManager
import pl.hejtownik.android.route.TorOffer
import pl.hejtownik.android.route.importStagedTorModule
import pl.hejtownik.android.route.routeControllerFor
import pl.hejtownik.core.route.RoutePolicy
import pl.hejtownik.android.settings.LocalSettingsStore
import pl.hejtownik.android.editor.KnownPeopleForgetter
import pl.hejtownik.android.moderation.ActionLogForgetter
import pl.hejtownik.android.trends.HistoryForgetter
import pl.hejtownik.android.tinder.TinderForgetter
import pl.hejtownik.android.stats.HejtoStatsGate
import pl.hejtownik.android.tinder.TinderGate
import pl.hejtownik.android.tinder.TinderStartupCheck
import pl.hejtownik.core.auth.PlatformHistoryStore
import pl.hejtownik.core.auth.PlatformSecretStore
import pl.hejtownik.tor.TorProcess

class HejtownikApp : Application(), SingletonImageLoader.Factory {

    override fun onCreate() {
        super.onCreate()


        if (TorProcess.isTorProcess(getProcessName())) return



        val route = routeControllerFor(RouteModeStore.of(this), torOffered = TorOffer.offered)
        val koin = startKoin {
            androidLogger(Level.ERROR)
            androidContext(this@HejtownikApp)

            modules(hejtownikModules(secretStore = PlatformSecretStore(this@HejtownikApp), route = route, historyStore = PlatformHistoryStore(this@HejtownikApp)) + debugModules(this@HejtownikApp))
        }.koin

        koin.get<RouteSwitcher>().resume()

        koin.get<TorModuleManager>()

        if (TorOffer.offered) importStagedTorModule(this)



        registerActivityLifecycleCallbacks(koin.get<ForegroundState>())
        koin.get<NotificationChannels>().ensure()
        koin.get<MessagingCoordinator>().start()
        koin.get<QuestReminderCoordinator>().start()
        koin.get<QuestWidgetCoordinator>().watch()

        startQuestAutomation(koin)
        koin.get<TinderForgetter>().start()
        koin.get<TinderStartupCheck>().start()
        koin.get<TinderGate>().start()
        koin.get<HejtoStatsGate>().start()
        koin.get<KnownPeopleForgetter>().start()
        koin.get<ActionLogForgetter>().start()
        koin.get<HistoryForgetter>().start()
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        val store = GlobalContext.get().get<LocalSettingsStore>()
        val route = GlobalContext.get().get<RoutePolicy>()
        return newAppImageLoader(
            context,
            animation = liveAnimationInputs(this, store),
            httpClient = { createImageHttpClient(routedImageEngine(route, IMAGE_MAX_BYTES)) },
        )
    }
}
