package pl.hejtownik.android.messages

import pl.hejtownik.designsystem.markdown.HejtoLink
import pl.hejtownik.designsystem.markdown.safeExternalUrlOrNull
import java.net.IDN

sealed interface MessageLinkDecision {

    data class Open(val link: HejtoLink) : MessageLinkDecision

    data class Confirm(val host: String, val url: String, val internationalised: Boolean = false) : MessageLinkDecision

    data object Refuse : MessageLinkDecision
}

private val HejtoHosts = setOf("hejto.pl", "www.hejto.pl")

fun decideMessageLink(link: HejtoLink): MessageLinkDecision = when (link) {
    is HejtoLink.External -> decideExternal(link.url)
    else -> MessageLinkDecision.Open(link)
}

private fun decideExternal(raw: String): MessageLinkDecision {
    val url = safeExternalUrlOrNull(raw) ?: return MessageLinkDecision.Refuse
    if (url.startsWith("mailto:")) {
        val host = url.removePrefix("mailto:").substringBefore('?').substringAfterLast('@', missingDelimiterValue = "").lowercase().trimEnd('.')
        return confirm(host, url)
    }
    val host = hostOf(url) ?: return MessageLinkDecision.Refuse
    val ascii = asciiHost(host) ?: return MessageLinkDecision.Refuse

    return if (ascii == host && ascii in HejtoHosts) MessageLinkDecision.Open(HejtoLink.External(url)) else confirm(host, url)
}

private fun confirm(host: String, url: String): MessageLinkDecision {
    if (host.isEmpty()) return MessageLinkDecision.Refuse
    val ascii = asciiHost(host) ?: return MessageLinkDecision.Refuse
    val punycode = ascii.split('.').any { it.startsWith("xn--") }
    return MessageLinkDecision.Confirm(host = ascii, url = url, internationalised = ascii != host || punycode)
}

private fun asciiHost(host: String): String? = try {
    IDN.toASCII(host, IDN.ALLOW_UNASSIGNED).lowercase()
} catch (e: IllegalArgumentException) {
    null
}

private fun hostOf(url: String): String? {
    val authority = url.substringAfter("://", missingDelimiterValue = "").takeWhile { it != '/' && it != '?' && it != '#' }
    val host = if (authority.startsWith("[")) authority.removePrefix("[").substringBefore(']') else authority.substringBefore(':')
    return host.lowercase().trimEnd('.').takeIf { it.isNotEmpty() }
}
