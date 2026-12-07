package pl.hejtownik.android.ui.settings

import java.net.URLEncoder

internal object PrivacyLinks {

    val optOutPages: List<String> = listOf(
        "https://adssettings.google.com",
        "https://optout.networkadvertising.org",
        "https://www.youronlinechoices.eu",
    )

    fun rodoObjectionMailto(subject: String, body: String): String = "mailto:?subject=${encode(subject)}&body=${encode(body)}"

    private fun encode(text: String): String = URLEncoder.encode(text, "UTF-8").replace("+", "%20")
}
