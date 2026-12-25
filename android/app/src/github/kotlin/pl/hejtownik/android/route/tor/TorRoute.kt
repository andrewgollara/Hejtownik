package pl.hejtownik.android.route.tor

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.produceIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import pl.hejtownik.android.route.HttpTunnelPortSource
import pl.hejtownik.android.route.RouteAvailability
import pl.hejtownik.android.route.RouteEngine
import pl.hejtownik.android.route.RouteFailure
import pl.hejtownik.android.route.TorModuleInventory
import pl.hejtownik.android.route.TorModuleOnDisk
import pl.hejtownik.core.route.RouteBlock
import pl.hejtownik.core.route.RouteController
import pl.hejtownik.core.route.RouteMode
import pl.hejtownik.tor.TorFailure
import pl.hejtownik.tor.TorStatus
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

class TorRoute(
    private val link: TorLink,
    private val keeper: TorKeeper,
    private val inventory: TorModuleInventory,
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val bootstrapTimeout: Duration = 90.seconds,
) : RouteEngine, HttpTunnelPortSource {

    override val mode: RouteMode = RouteMode.Tor

    override val availability: RouteAvailability = RouteAvailability.Available

    private val httpPort = MutableStateFlow<Int?>(null)

    override val httpTunnelPort: StateFlow<Int?> get() = httpPort

    @Volatile
    private var running: Job? = null

    override suspend fun start(controller: RouteController) {
        stopRunning()

        when (withContext(io) { inventory.inspect() }) {
            TorModuleOnDisk.Present -> Unit
            TorModuleOnDisk.Damaged -> return controller.report(mode, RouteBlock.ModuleInvalid)
            TorModuleOnDisk.Absent, TorModuleOnDisk.Outdated, TorModuleOnDisk.UnsupportedPhone -> return controller.report(mode, RouteBlock.ModuleMissing)
        }
        controller.report(mode, RouteBlock.Starting(null))

        running = scope.launch { supervise(controller) }
    }

    override suspend fun stop() {
        stopRunning()
        httpPort.value = null

        link.end()
    }

    override suspend fun reapStray() {
        link.end()
    }

    private suspend fun stopRunning() {
        running?.cancelAndJoin()
        running = null
    }

    private suspend fun startWhenVisible(): TorStart = coroutineScope {
        val idler = launch {
            keeper.awaitIdle()
            withContext(NonCancellable) { link.end() }
        }
        try {
            keeper.startWhenVisible()
        } finally {
            idler.cancel()
        }
    }

    private enum class Outcome { Idle, Done }

    private suspend fun supervise(controller: RouteController) {
        try {
            while (true) {
                when (startWhenVisible()) {
                    TorStart.Refused -> return controller.report(mode, RouteBlock.Failed(RouteFailure.TorStartRefused))
                    TorStart.Started -> Unit
                }
                if (cycle(controller) != Outcome.Idle) return


                controller.report(mode, RouteBlock.Starting(null))
                httpPort.value = null
                withContext(NonCancellable) { link.end() }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {


            httpPort.value = null
            controller.report(mode, RouteBlock.Failed(RouteFailure.StartFailed))
            try {
                withContext(NonCancellable) { link.end() }
            } catch (_: Exception) {

            }
        }
    }

    private suspend fun cycle(controller: RouteController): Outcome = coroutineScope {
        val result = CompletableDeferred<Outcome>()
        val watcher = launch {
            try {
                watch(controller)
                result.complete(Outcome.Done)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                result.completeExceptionally(e)
            }
        }
        val idler = launch {
            keeper.awaitIdle()
            result.complete(Outcome.Idle)
        }
        try {
            result.await()
        } finally {
            watcher.cancelAndJoin()
            idler.cancelAndJoin()
        }
    }

    private enum class Step { Continue, Ready, Finished }

    private suspend fun watch(controller: RouteController) = coroutineScope {
        val events = link.connect().produceIn(this)
        try {
            var step = withTimeoutOrNull(bootstrapTimeout) {
                var current = Step.Continue
                while (current == Step.Continue) current = handle(controller, events.receive(), ready = false)
                current
            }
            when (step) {
                null -> {
                    controller.report(mode, RouteBlock.Failed(RouteFailure.TorTimeout))
                    withContext(NonCancellable) { link.end() }
                    return@coroutineScope
                }
                Step.Finished -> {
                    withContext(NonCancellable) { link.end() }
                    return@coroutineScope
                }
                else -> Unit
            }
            step = Step.Continue
            while (step == Step.Continue) step = handle(controller, events.receive(), ready = true)
            httpPort.value = null
            withContext(NonCancellable) { link.end() }
        } finally {
            events.cancel()
        }
    }

    private fun handle(controller: RouteController, event: TorLinkEvent, ready: Boolean): Step = when (event) {
        TorLinkEvent.Gone -> {
            controller.report(mode, RouteBlock.Failed(RouteFailure.TorStopped))
            Step.Finished
        }
        TorLinkEvent.Refused -> {
            controller.report(mode, RouteBlock.Failed(RouteFailure.StartFailed))
            Step.Finished
        }
        is TorLinkEvent.Status -> when (val status = event.status) {
            is TorStatus.Starting -> {

                if (!ready) controller.report(mode, RouteBlock.Starting(status.percent))
                Step.Continue
            }
            is TorStatus.Ready -> {
                httpPort.value = status.httpTunnelPort
                controller.reportReady(mode, status.socksPort)
                if (ready) Step.Continue else Step.Ready
            }
            is TorStatus.Failed -> {
                controller.report(mode, blockOf(status.why))
                Step.Finished
            }
        }
    }

    private fun blockOf(failure: TorFailure): RouteBlock = when (failure) {
        TorFailure.ModuleMissing -> RouteBlock.ModuleMissing
        TorFailure.ModuleInvalid -> RouteBlock.ModuleInvalid
        TorFailure.LinkFailed, TorFailure.NoListener, TorFailure.RunnerStopped, TorFailure.Unknown -> RouteBlock.Failed(RouteFailure.TorStopped)
    }
}
