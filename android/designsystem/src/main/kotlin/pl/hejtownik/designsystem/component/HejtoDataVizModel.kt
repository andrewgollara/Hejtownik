package pl.hejtownik.designsystem.component

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import kotlin.math.abs
import kotlin.math.roundToLong

enum class HejtoTone { Neutral, Good, Notice, Bad, Critical }

@Immutable
class ToneColors(val container: Color, val onContainer: Color, val graphic: Color)

internal fun toneColors(tone: HejtoTone, scheme: ColorScheme): ToneColors = when (tone) {
    HejtoTone.Neutral -> ToneColors(scheme.surfaceVariant, scheme.onSurfaceVariant, scheme.onSurfaceVariant)
    HejtoTone.Good -> ToneColors(scheme.secondaryContainer, scheme.onSecondaryContainer, scheme.secondary)
    HejtoTone.Notice -> ToneColors(scheme.tertiaryContainer, scheme.onTertiaryContainer, scheme.tertiary)
    HejtoTone.Bad -> ToneColors(scheme.errorContainer, scheme.onErrorContainer, scheme.error)
    HejtoTone.Critical -> ToneColors(scheme.error, scheme.onError, scheme.error)
}

enum class HejtoAgeStep { Fresh, Notice, Late, Overdue }

object HejtoAgeThresholds {
    const val NoticeMillis: Long = 30 * 60_000L
    const val LateMillis: Long = 2 * 60 * 60_000L
    const val OverdueMillis: Long = 6 * 60 * 60_000L
}

fun hejtoAgeStep(ageMillis: Long): HejtoAgeStep = when {
    ageMillis >= HejtoAgeThresholds.OverdueMillis -> HejtoAgeStep.Overdue
    ageMillis >= HejtoAgeThresholds.LateMillis -> HejtoAgeStep.Late
    ageMillis >= HejtoAgeThresholds.NoticeMillis -> HejtoAgeStep.Notice
    else -> HejtoAgeStep.Fresh
}

internal fun HejtoAgeStep.tone(): HejtoTone = when (this) {
    HejtoAgeStep.Fresh -> HejtoTone.Neutral
    HejtoAgeStep.Notice -> HejtoTone.Notice
    HejtoAgeStep.Late -> HejtoTone.Bad
    HejtoAgeStep.Overdue -> HejtoTone.Critical
}

enum class HejtoSeverity { Info, Warn, Alert }

internal fun HejtoSeverity.tone(): HejtoTone = when (this) {
    HejtoSeverity.Info -> HejtoTone.Neutral
    HejtoSeverity.Warn -> HejtoTone.Notice
    HejtoSeverity.Alert -> HejtoTone.Critical
}

enum class HejtoFreshnessState { Live, Calm, Stale, Offline, Paused, DailyLimit, SessionExpired }

internal fun HejtoFreshnessState.tone(): HejtoTone = when (this) {
    HejtoFreshnessState.Live -> HejtoTone.Good
    HejtoFreshnessState.Calm -> HejtoTone.Neutral
    HejtoFreshnessState.Stale -> HejtoTone.Notice
    HejtoFreshnessState.Offline -> HejtoTone.Bad
    HejtoFreshnessState.Paused -> HejtoTone.Neutral
    HejtoFreshnessState.DailyLimit -> HejtoTone.Notice
    HejtoFreshnessState.SessionExpired -> HejtoTone.Bad
}

internal val HejtoFreshnessState.isCurrent: Boolean get() = this == HejtoFreshnessState.Live || this == HejtoFreshnessState.Calm

enum class HejtoAgeUnit { Seconds, Minutes, Hours, Days }

data class HejtoAge(val value: Int, val unit: HejtoAgeUnit)

fun hejtoAge(ageMillis: Long): HejtoAge {
    val seconds = (ageMillis.coerceAtLeast(0L) / 1000L)
    return when {
        seconds < 60 -> HejtoAge(seconds.toInt(), HejtoAgeUnit.Seconds)
        seconds < 3600 -> HejtoAge((seconds / 60).toInt(), HejtoAgeUnit.Minutes)
        seconds < 86_400 -> HejtoAge((seconds / 3600).toInt(), HejtoAgeUnit.Hours)
        else -> HejtoAge((seconds / 86_400).coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), HejtoAgeUnit.Days)
    }
}

internal fun coarseHejtoAge(ageMillis: Long): HejtoAge? = hejtoAge(ageMillis).takeIf { it.unit != HejtoAgeUnit.Seconds }

const val HejtoAnnouncementIntervalMillis: Long = 10_000L

const val HejtoPulseMillis: Int = 600

internal fun pulseMillis(reducedMotion: Boolean): Int = if (reducedMotion) 0 else HejtoPulseMillis

internal fun announcementDelayMillis(lastAnnouncedAtMillis: Long?, nowMillis: Long, intervalMillis: Long = HejtoAnnouncementIntervalMillis): Long {
    if (lastAnnouncedAtMillis == null) return 0L
    return (lastAnnouncedAtMillis + intervalMillis - nowMillis).coerceIn(0L, intervalMillis)
}

enum class HejtoTrend { Unknown, Up, Down, Flat }

data class HejtoSparklineSummary(val samples: Int, val gaps: Int, val min: Float?, val max: Float?, val trend: HejtoTrend) {
    val isEmpty: Boolean get() = samples < HejtoSparklineMinSamples
}

const val HejtoSparklineMinSamples = 2

private const val FlatShare = 0.1f

private fun Float?.isReal(): Boolean = this != null && !this.isNaN() && !this.isInfinite()

fun summarizeSparkline(values: List<Float?>): HejtoSparklineSummary {
    val first = values.indexOfFirst { it.isReal() }
    if (first < 0) return HejtoSparklineSummary(0, 0, null, null, HejtoTrend.Unknown)
    val last = values.indexOfLast { it.isReal() }
    val real = values.filter { it.isReal() }.map { it!! }
    val gaps = (first..last).count { !values[it].isReal() }
    val min = real.min()
    val max = real.max()
    val trend = when {
        real.size < HejtoSparklineMinSamples -> HejtoTrend.Unknown
        max == min -> HejtoTrend.Flat
        else -> {
            val change = real.last() - real.first()
            when {
                abs(change) < (max - min) * FlatShare -> HejtoTrend.Flat
                change > 0 -> HejtoTrend.Up
                else -> HejtoTrend.Down
            }
        }
    }
    return HejtoSparklineSummary(real.size, gaps, min, max, trend)
}

fun formatSparklineValue(value: Float): String {
    val rounded = value.roundToLong()
    if (abs(value - rounded) < 0.05f) return rounded.toString()
    val tenths = (abs(value) * 10).roundToLong()
    val sign = if (value < 0) "-" else ""
    return sign + (tenths / 10) + "," + (tenths % 10)
}

internal class SparklineGeometry(
    val segments: List<List<Offset>>,
    val singles: List<Offset>,
    val min: Offset?,
    val max: Offset?,
    val last: Offset?,
)

internal fun sparklineGeometry(values: List<Float?>, width: Float, height: Float, inset: Float): SparklineGeometry {
    val real = values.filter { it.isReal() }.map { it!! }
    if (real.isEmpty()) return SparklineGeometry(emptyList(), emptyList(), null, null, null)
    val lo = real.min()
    val hi = real.max()
    val usableW = (width - 2 * inset).coerceAtLeast(0f)
    val usableH = (height - 2 * inset).coerceAtLeast(0f)
    fun x(i: Int): Float = if (values.size <= 1) width / 2 else inset + usableW * i / (values.size - 1)
    fun y(v: Float): Float = if (hi == lo) height / 2 else inset + usableH * (1f - (v - lo) / (hi - lo))
    val segments = mutableListOf<List<Offset>>()
    val singles = mutableListOf<Offset>()
    var run = mutableListOf<Offset>()
    fun flush() {
        if (run.size == 1) singles += run[0] else if (run.size > 1) segments += run
        run = mutableListOf()
    }
    var minAt: Offset? = null
    var maxAt: Offset? = null
    var lastAt: Offset? = null
    var lastIndex = -1
    values.forEachIndexed { i, v ->
        if (v.isReal()) {
            val p = Offset(x(i), y(v!!))
            run += p
            if (minAt == null && v == lo) minAt = p
            if (maxAt == null && v == hi) maxAt = p
            lastAt = p
            lastIndex = i
        } else {
            flush()
        }
    }
    flush()
    return SparklineGeometry(segments, singles, if (hi == lo) null else minAt, if (hi == lo) null else maxAt, lastAt.takeIf { lastIndex == values.lastIndex })
}

internal fun statTileSentence(head: String, delta: String?, staleNote: String?, chart: String?): String = buildString {
    append(head)
    if (delta != null) append(", ").append(delta)
    if (staleNote != null) append(", ").append(staleNote)
    if (chart != null) append(". ").append(chart)
}
