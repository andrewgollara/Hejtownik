package pl.hejtownik.android.commandcenter

import androidx.compose.runtime.Immutable
import pl.hejtownik.core.livewatch.LiveStatus
import pl.hejtownik.core.livewatch.SourceStatus
import pl.hejtownik.core.livewatch.TrendsSnapshot
import pl.hejtownik.core.livewatch.hot.HotSpotsSnapshot
import pl.hejtownik.core.livewatch.hot.HotThreadsSnapshot

@Immutable
data class PulseTile(
    val value: Int?,
    val atLeast: Boolean = false,
    val deltaSinceOpen: Int? = null,
    val deltaHour: Int? = null,
    val series: List<Float?> = emptyList(),
    val source: SourceStatus? = null,
)

@Immutable
data class PulseState(
    val pending: PulseTile,
    val posts: PulseTile,
    val comments: PulseTile,
    val watch: PulseTile,
)

@Immutable
data class CommandCenterState(
    val status: LiveStatus,
    val userPaused: Boolean,
    val refreshing: Boolean,
    val pulse: PulseState,
    val trends: TrendsSnapshot = TrendsSnapshot.Empty,
    val watch: WatchWidgetState = WatchWidgetState.Hidden,
    val hotThreads: HotThreadsSnapshot = HotThreadsSnapshot.Empty,
    val hotSpots: HotSpotsSnapshot = HotSpotsSnapshot.Empty,
)
