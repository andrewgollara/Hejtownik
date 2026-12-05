package pl.hejtownik.designsystem.component

internal object PictureRatios {
    private const val Capacity = 256

    private val ratios = object : LinkedHashMap<String, Float>(Capacity, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Float>): Boolean = size > Capacity
    }

    fun of(url: String): Float? = synchronized(ratios) { ratios[url] }

    fun put(url: String, ratio: Float) {
        if (ratio.isFinite() && ratio > 0f) synchronized(ratios) { ratios[url] = ratio }
    }

    fun clear() = synchronized(ratios) { ratios.clear() }
}
