package pl.hejtownik.android.commandcenter.demo

import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.DisposableHandle
import kotlinx.coroutines.Delay
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Runnable
import kotlin.coroutines.CoroutineContext
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

internal const val DEMO_FAST_FACTOR: Int = 60

internal class DemoTime(private val real: Clock = Clock.System) : Clock {
    private var anchorReal: Instant = real.now()
    private var anchorDemo: Instant = anchorReal
    private var speed: Int = 1

    @Synchronized
    override fun now(): Instant = anchorDemo + (real.now() - anchorReal) * speed.toDouble()

    @Synchronized
    fun setFast(on: Boolean) {
        val shown = now()
        anchorReal = real.now()
        anchorDemo = shown
        speed = if (on) DEMO_FAST_FACTOR else 1
    }

    @Synchronized
    fun factor(): Int = speed

    @OptIn(ExperimentalCoroutinesApi::class)
    val dispatcher: CoroutineDispatcher = ScaledDispatcher(Dispatchers.Default.limitedParallelism(1), ::factor)

    fun close() = (dispatcher as ScaledDispatcher).close()
}

@OptIn(InternalCoroutinesApi::class)
internal class ScaledDispatcher(
    private val base: CoroutineDispatcher,
    private val factor: () -> Int,
) : CoroutineDispatcher(), Delay {
    private val timers = CoroutineScope(SupervisorJob() + base)

    override fun isDispatchNeeded(context: CoroutineContext): Boolean = base.isDispatchNeeded(context)

    override fun dispatch(context: CoroutineContext, block: Runnable) = base.dispatch(context, block)

    private fun scaled(timeMillis: Long): Long = (timeMillis / factor().coerceAtLeast(1)).coerceAtLeast(if (timeMillis > 0) 1 else 0)

    override fun scheduleResumeAfterDelay(timeMillis: Long, continuation: CancellableContinuation<Unit>) {
        val timer = timers.launch {
            delay(scaled(timeMillis).milliseconds)
            with(continuation) { this@ScaledDispatcher.resumeUndispatched(Unit) }
        }
        continuation.invokeOnCancellation { timer.cancel() }
    }

    override fun invokeOnTimeout(timeMillis: Long, block: Runnable, context: CoroutineContext): DisposableHandle {
        val timer = timers.launch {
            delay(scaled(timeMillis).milliseconds)
            block.run()
        }
        return DisposableHandle { timer.cancel() }
    }

    fun close() = timers.cancel()
}
