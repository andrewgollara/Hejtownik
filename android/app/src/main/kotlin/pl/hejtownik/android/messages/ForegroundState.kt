package pl.hejtownik.android.messages

import android.app.Activity
import android.app.Application
import android.os.Bundle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.atomic.AtomicInteger

class ForegroundState : Application.ActivityLifecycleCallbacks {
    private val started = AtomicInteger(0)

    private val flow = MutableStateFlow(false)

    val isForeground: Boolean get() = started.get() > 0

    val foreground: StateFlow<Boolean> get() = flow

    fun activityStarted() {
        started.incrementAndGet()
        flow.value = true
    }

    fun activityStopped() {

        flow.value = started.updateAndGet { if (it > 0) it - 1 else 0 } > 0
    }

    override fun onActivityStarted(activity: Activity) = activityStarted()
    override fun onActivityStopped(activity: Activity) = activityStopped()
    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}
