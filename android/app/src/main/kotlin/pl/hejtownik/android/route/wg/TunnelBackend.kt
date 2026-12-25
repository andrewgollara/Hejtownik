package pl.hejtownik.android.route.wg

import android.content.Intent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class TunnelStats(val lastHandshakeEpochMillis: Long?, val rxBytes: Long, val txBytes: Long)

enum class TunnelFailure { NotAuthorized, DnsFailure, VpnNotStarted, TunnelNotCreated, ActivationFailed, InvalidConfig, Other }

class TunnelStartException(val failure: TunnelFailure) : Exception(failure.name)

interface TunnelBackend {
    val available: Boolean

    val isUp: StateFlow<Boolean>

    fun consentIntent(): Intent?

    suspend fun up(config: WgConfig)

    suspend fun down()

    suspend fun poke(config: WgConfig)

    suspend fun stats(config: WgConfig): TunnelStats?
}

object NoTunnelBackend : TunnelBackend {
    override val available: Boolean = false
    override val isUp: StateFlow<Boolean> = MutableStateFlow(false)
    override fun consentIntent(): Intent? = null
    override suspend fun up(config: WgConfig) = throw TunnelStartException(TunnelFailure.Other)
    override suspend fun down() = Unit
    override suspend fun poke(config: WgConfig) = Unit
    override suspend fun stats(config: WgConfig): TunnelStats? = null
}
