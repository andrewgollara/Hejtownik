package pl.hejtownik.android.settings

sealed interface SecretTap {

    data object Quiet : SecretTap

    data class Countdown(val remaining: Int) : SecretTap

    data object Open : SecretTap
}

class SecretTapCounter(
    private val required: Int = 7,
    private val hintFrom: Int = 3,
    val maxGapMillis: Long = 3_000,
) {
    init {
        require(required >= 1) { "at least one tap is needed" }
        require(hintFrom in 1 until required) { "the countdown must start before the last tap" }
        require(maxGapMillis > 0) { "the gap between taps must be positive" }
    }

    private var count = 0
    private var lastTapMillis = 0L

    fun tap(nowMillis: Long): SecretTap {
        val gap = nowMillis - lastTapMillis
        if (count > 0 && (gap < 0 || gap > maxGapMillis)) count = 0
        count++
        lastTapMillis = nowMillis
        return when {
            count >= required -> {
                count = 0
                SecretTap.Open
            }
            count >= hintFrom -> SecretTap.Countdown(remaining = required - count)
            else -> SecretTap.Quiet
        }
    }
}
