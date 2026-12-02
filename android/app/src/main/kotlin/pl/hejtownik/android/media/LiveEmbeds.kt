package pl.hejtownik.android.media

class LiveEmbeds {
    private var live = 0

    fun opened(): Boolean {
        val alone = live == 0
        live++
        return alone
    }

    fun closed(): Boolean {
        if (live > 0) live--
        return live == 0
    }
}
