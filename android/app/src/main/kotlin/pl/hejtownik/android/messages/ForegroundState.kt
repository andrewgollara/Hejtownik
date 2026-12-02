package pl.hejtownik.android.messages

import android.app.Activity
import android.app.Application
import android.os.Bundle
import java.util.concurrent.atomic.AtomicInteger

class ForegroundState : Application.ActivityLifecycleCallbacks {
    private val started = AtomicInteger(0)

    val isForeground: Boolean get() = started.get() > 0

    fun activityStarted() {
        started.incrementAndGet()
    }

    fun activityStopped() {

        started.updateAndGet { if (it > 0) it - 1 else 0 }
    }

    override fun onActivityStarted(activity: Activity) = activityStarted()
    override fun onActivityStopped(activity: Activity) = activityStopped()
    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}
