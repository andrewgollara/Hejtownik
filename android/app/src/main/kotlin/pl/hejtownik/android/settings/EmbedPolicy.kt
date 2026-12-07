package pl.hejtownik.android.settings

enum class EmbedPolicy(val stored: String, val tapStartsPlayer: Boolean) {

    Ask("ask", true),

    Always("always", true),

    Never("never", false),
    ;

    companion object {
        fun fromStored(value: String?): EmbedPolicy = entries.firstOrNull { it.stored == value } ?: Ask
    }
}
