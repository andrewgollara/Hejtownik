package pl.hejtownik.android.route.wg

import android.content.Intent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import pl.hejtownik.android.route.RouteAvailability
import pl.hejtownik.android.route.RouteCheck
import pl.hejtownik.android.route.RouteEngine
import pl.hejtownik.android.route.RouteFailure
import pl.hejtownik.android.route.RouteUnavailable
import pl.hejtownik.core.route.RouteBlock
import pl.hejtownik.core.route.RouteController
import pl.hejtownik.core.route.RouteMode
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

sealed interface WgSetup {
    data object Loading : WgSetup

    data object None : WgSetup

    data object Invalid : WgSetup

    data class Saved(val summary: WgSummary) : WgSetup
}

class WireGuardRoute(
    private val backend: TunnelBackend,
    private val store: WgConfigStore,
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
    private val handshakeTimeout: Duration = WgFailure.HANDSHAKE_SECONDS.seconds,
    private val pollInterval: Duration = 500.milliseconds,
    private val pokeInterval: Duration = 3.seconds,
    private val foreground: StateFlow<Boolean> = MutableStateFlow(true),
) : RouteEngine {

    override val mode: RouteMode = RouteMode.WireGuard

    private val setupState = MutableStateFlow<WgSetup>(WgSetup.Loading)

    val setup: StateFlow<WgSetup> get() = setupState

    @Volatile
    private var running: Job? = null

    init {
        scope.launch { refresh() }
    }

    override val availability: RouteAvailability
        get() = when {
            !backend.available -> RouteAvailability.Unavailable(RouteUnavailable.NotInThisVersion)
            setupState.value is WgSetup.Saved -> RouteAvailability.Available
            else -> RouteAvailability.Unavailable(RouteUnavailable.NoConfig)
        }

    private suspend fun refresh() {
        setupState.value = when (val loaded = store.load()) {
            WgLoad.Missing -> WgSetup.None
            WgLoad.Invalid -> WgSetup.Invalid
            is WgLoad.Loaded -> WgSetup.Saved(loaded.config.summary)
        }
    }

    suspend fun save(config: WgConfig): Boolean = store.save(config).also { refresh() }

    suspend fun delete() {
        store.delete()
        refresh()
    }

    fun consentIntent(): Intent? = backend.consentIntent()

    override suspend fun start(controller: RouteController) {
        stopRunning()
        if (!backend.available) return controller.report(mode, RouteBlock.Failed(RouteFailure.NotAvailable))
        val config = when (val loaded = store.load()) {
            WgLoad.Missing -> return controller.report(mode, RouteBlock.Failed(RouteFailure.NoConfig))

            WgLoad.Invalid -> return controller.report(mode, RouteBlock.Failed(store.rejection()?.let { WgFailure.invalidField(it.kind) } ?: RouteFailure.InvalidConfig))
            is WgLoad.Loaded -> loaded.config
        }
        if (backend.consentIntent() != null) return controller.report(mode, RouteBlock.ConsentNeeded)
        controller.report(mode, RouteBlock.Starting(null))

        running = scope.launch { bringUp(controller, config) }
    }

    override suspend fun stop() {
        stopRunning()


        repeat(2) {
            try {
                backend.down()
                return
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {

            }
        }
    }

    private suspend fun stopRunning() {
        running?.cancelAndJoin()
        running = null
    }

    private enum class Outcome { HandshakeSeen, TunnelLost }

    private suspend fun bringUp(controller: RouteController, config: WgConfig) {
        try {
            bringUpGuarded(controller, config)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {

            controller.report(mode, RouteBlock.Failed(RouteFailure.StartFailed))
        }
    }

    private suspend fun bringUpGuarded(controller: RouteController, config: WgConfig) {

        foreground.first { it }
        val startedAt = clock()
        try {
            backend.up(config)
        } catch (e: CancellationException) {
            throw e
        } catch (e: TunnelStartException) {
            return controller.report(mode, reasonOf(e.failure))
        } catch (_: Exception) {

            return controller.report(mode, RouteBlock.Failed(RouteFailure.StartFailed))
        }
        val outcome = withTimeoutOrNull(handshakeTimeout) { awaitHandshake(config, startedAt) }
        when (outcome) {
            null -> return controller.report(mode, RouteBlock.Failed(timeoutReason(config)))
            Outcome.TunnelLost -> return controller.report(mode, RouteBlock.TunnelDown)
            Outcome.HandshakeSeen -> controller.reportReady(mode)
        }
        backend.isUp.first { !it }
        controller.report(mode, RouteBlock.TunnelDown)
    }

    private suspend fun timeoutReason(config: WgConfig): String {
        val sent = try {
            backend.stats(config)?.txBytes
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        return if (sent == 0L) WgFailure.NothingSent else RouteFailure.HandshakeTimeout
    }

    private suspend fun awaitHandshake(config: WgConfig, startedAt: Long): Outcome {
        var sincePoke = pokeInterval
        while (true) {
            if (!backend.isUp.value) return Outcome.TunnelLost
            if (sincePoke >= pokeInterval) {
                sincePoke = Duration.ZERO
                try {
                    backend.poke(config)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {

                }
            }
            val handshake = try {
                backend.stats(config)?.lastHandshakeEpochMillis
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (handshake != null && handshake >= startedAt - HANDSHAKE_SLACK_MS) return Outcome.HandshakeSeen
            delay(pollInterval)
            sincePoke += pollInterval
        }
    }

    private fun reasonOf(failure: TunnelFailure): RouteBlock = when (failure) {
        TunnelFailure.NotAuthorized -> RouteBlock.ConsentNeeded
        TunnelFailure.DnsFailure -> RouteBlock.Failed(RouteFailure.ServerNotFound)
        TunnelFailure.InvalidConfig -> RouteBlock.Failed(RouteFailure.InvalidConfig)
        TunnelFailure.VpnNotStarted -> RouteBlock.Failed(WgFailure.VpnNotStarted)
        TunnelFailure.TunnelNotCreated, TunnelFailure.ActivationFailed -> RouteBlock.Failed(WgFailure.TunnelRefused)
        TunnelFailure.Other -> RouteBlock.Failed(RouteFailure.StartFailed)
    }

    override suspend fun check(): RouteCheck {
        val config = (store.load() as? WgLoad.Loaded)?.config ?: return RouteCheck.TunnelNotUp
        val stats = try {
            backend.stats(config)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        } ?: return RouteCheck.TunnelNotUp
        val age = stats.lastHandshakeEpochMillis?.let { ((clock() - it) / 1000).coerceAtLeast(0) }
        return RouteCheck.Handshake(ageSeconds = age, rxBytes = stats.rxBytes, txBytes = stats.txBytes)
    }

    private companion object {
        const val HANDSHAKE_SLACK_MS = 1_000L
    }
}
