package pl.hejtownik.android.settings

enum class AnimatedImages(val stored: String) {
    Always("always"),

    WifiOnly("wifi"),

    Never("never"),
    ;

    companion object {
        fun fromStored(value: String?): AnimatedImages = entries.firstOrNull { it.stored == value } ?: Always
    }
}
