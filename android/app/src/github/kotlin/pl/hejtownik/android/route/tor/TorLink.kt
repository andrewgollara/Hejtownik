package pl.hejtownik.android.route.tor

import kotlinx.coroutines.flow.Flow
import pl.hejtownik.tor.TorStatus

sealed interface TorLinkEvent {
    data class Status(val status: TorStatus) : TorLinkEvent

    data object Gone : TorLinkEvent

    data object Refused : TorLinkEvent
}

interface TorLink {
    fun connect(): Flow<TorLinkEvent>

    suspend fun end()
}
