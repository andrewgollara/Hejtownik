package pl.hejtownik.android.route

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import pl.hejtownik.core.route.RouteBlock
import pl.hejtownik.core.route.RouteController
import pl.hejtownik.core.route.RouteMode
import pl.hejtownik.core.route.RoutePolicy
import pl.hejtownik.core.route.RouteState

data class RouteView(val mode: RouteMode, val state: RouteState)

fun RoutePolicy.view(): Flow<RouteView> = combine(state, epoch) { current, _ -> RouteView(mode, current) }.distinctUntilChanged()

sealed interface RouteChange {
    data object Accepted : RouteChange

    data object AlreadyThere : RouteChange

    data class Unavailable(val why: RouteUnavailable) : RouteChange

    data object ModuleNeeded : RouteChange

    data object NoControl : RouteChange
}

class RouteSwitcher(
    private val controller: RouteController?,
    private val engines: List<RouteEngine>,
    private val scope: CoroutineScope,
) {
    private val lock = Mutex()

    val policy: RoutePolicy get() = controller ?: RoutePolicy.Off

    private fun engine(mode: RouteMode): RouteEngine? = engines.firstOrNull { it.mode == mode }

    fun availability(mode: RouteMode): RouteAvailability = when (mode) {
        RouteMode.Off -> RouteAvailability.Available
        else -> engine(mode)?.availability ?: RouteAvailability.Unavailable(RouteUnavailable.NotInThisVersion)
    }

    @Volatile
    private var requested: RouteMode = controller?.mode ?: RouteMode.Off

    fun select(mode: RouteMode): RouteChange {
        val route = controller ?: return RouteChange.NoControl
        synchronized(this) {
            if (mode == requested) return RouteChange.AlreadyThere
            (availability(mode) as? RouteAvailability.Unavailable)?.let { return RouteChange.Unavailable(it.why) }
            requested = mode
        }
        scope.launch { guarded { lock.withLock { settle(route) } } }
        return RouteChange.Accepted
    }

    fun disable(): RouteChange = select(RouteMode.Off)

    fun disableAndThen(afterOff: suspend () -> Unit): RouteChange {
        val route = controller ?: return RouteChange.NoControl
        val change = synchronized(this) {
            if (requested == RouteMode.Off) {
                RouteChange.AlreadyThere
            } else {
                requested = RouteMode.Off
                RouteChange.Accepted
            }
        }
        scope.launch { guarded { lock.withLock { settle(route); afterOff() } } }
        return change
    }

    suspend fun check(mode: RouteMode): RouteCheck {
        if (mode == RouteMode.Off) return RouteCheck.NotAvailable
        val engine = engine(mode) ?: return RouteCheck.NotAvailable
        return try {
            engine.check()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            RouteCheck.NotAvailable
        }
    }

    fun resume() {
        val route = controller ?: return
        scope.launch {
            guarded {
                lock.withLock {


                    val mode = route.mode
                    for (engine in engines) {
                        if (engine.mode == mode) continue
                        try {
                            engine.reapStray()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {

                        }
                    }
                    if (mode != RouteMode.Off && requested == mode) start(route, mode)
                }
            }
        }
    }

    fun retry() {
        val route = controller ?: return
        if (route.mode == RouteMode.Off) return
        scope.launch {
            guarded {
                lock.withLock {
                    val mode = route.mode

                    if (mode == RouteMode.Off || requested != mode) return@withLock
                    route.report(mode, RouteBlock.Starting(null))
                    stop(mode)
                    start(route, mode)
                }
            }
        }
    }

    private suspend fun guarded(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {

        }
    }

    private suspend fun settle(route: RouteController) {
        while (true) {
            val first = requested
            if (first == route.mode) return
            val old = route.mode
            var target = first

            var writeFailure: Exception? = null
            try {
                route.beginSwitch(first)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                writeFailure = e
            }
            try {
                stop(old)
                while (requested != target) {
                    target = requested
                    route.beginSwitch(target)
                }
            } finally {

                route.completeSwitch()
            }
            if (target != RouteMode.Off) start(route, target)
            writeFailure?.let { throw it }
        }
    }

    private suspend fun stop(mode: RouteMode) {
        if (mode == RouteMode.Off) return
        try {
            engine(mode)?.stop()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {

        }
    }

    private suspend fun start(route: RouteController, mode: RouteMode) {
        val engine = engine(mode)
        if (engine == null) {
            route.report(mode, RouteBlock.Failed(RouteFailure.NotAvailable))
            return
        }
        try {
            engine.start(route)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            route.report(mode, RouteBlock.Failed(RouteFailure.StartFailed))
        }
    }
}
