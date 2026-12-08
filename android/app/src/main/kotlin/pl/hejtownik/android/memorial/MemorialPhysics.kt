package pl.hejtownik.android.memorial

data class MemorialBody(val x: Float, val y: Float, val vx: Float, val vy: Float, val width: Float, val height: Float) {

    fun step(deltaSeconds: Float, areaWidth: Float, areaHeight: Float): MemorialBody {
        val dt = deltaSeconds.coerceAtLeast(0f)
        val (nx, nvx) = reflect(x + vx * dt, vx, areaWidth - width)
        val (ny, nvy) = reflect(y + vy * dt, vy, areaHeight - height)
        return copy(x = nx, y = ny, vx = nvx, vy = nvy)
    }
}

internal fun reflect(position: Float, velocity: Float, max: Float): Pair<Float, Float> {
    if (max <= 0f) return 0f to velocity
    val period = 2f * max
    var folded = position % period
    if (folded < 0f) folded += period
    return if (folded <= max) folded to velocity else (period - folded) to -velocity
}
