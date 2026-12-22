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
import pl.hejtownik.android.messages.ForegroundState
import pl.hejtownik.android.messages.MessagingCoordinator
import pl.hejtownik.android.quests.reminder.QuestReminderCoordinator
import pl.hejtownik.android.messages.notify.NotificationChannels
import pl.hejtownik.android.image.HttpsOnlyImageInterceptor
import pl.hejtownik.android.image.liveAnimationInputs
import pl.hejtownik.android.image.newAppImageLoader
import pl.hejtownik.android.settings.LocalSettingsStore
import pl.hejtownik.android.editor.KnownPeopleForgetter
import pl.hejtownik.android.tinder.TinderForgetter
import pl.hejtownik.android.tinder.TinderGate
import pl.hejtownik.android.tinder.TinderStartupCheck
import pl.hejtownik.core.auth.PlatformSecretStore

class HejtownikApp : Application(), SingletonImageLoader.Factory {

    override fun onCreate() {
        super.onCreate()
        val koin = startKoin {
            androidLogger(Level.ERROR)
            androidContext(this@HejtownikApp)

            modules(hejtownikModules(secretStore = PlatformSecretStore(this@HejtownikApp)) + debugModules(this@HejtownikApp))
        }.koin



        registerActivityLifecycleCallbacks(koin.get<ForegroundState>())
        koin.get<NotificationChannels>().ensure()
        koin.get<MessagingCoordinator>().start()
        koin.get<QuestReminderCoordinator>().start()
        koin.get<TinderForgetter>().start()
        koin.get<TinderStartupCheck>().start()
        koin.get<TinderGate>().start()
        koin.get<KnownPeopleForgetter>().start()
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        val store = GlobalContext.get().get<LocalSettingsStore>()
        return newAppImageLoader(context, animation = liveAnimationInputs(this, store))
    }
}
