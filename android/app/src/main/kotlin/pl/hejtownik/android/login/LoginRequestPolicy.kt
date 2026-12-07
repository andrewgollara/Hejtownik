package pl.hejtownik.android.login

import java.net.URI

object LoginRequestPolicy {

    const val BLOCK_THIRD_PARTY = true

    val extraAllowedHosts: Set<String> = setOf("challenges.cloudflare.com")

    fun isAllowed(url: String?, blocking: Boolean = BLOCK_THIRD_PARTY): Boolean {
        if (!blocking) return true
        val uri = try {
            URI(url ?: return false)
        } catch (e: Exception) {
            return false
        }
        val scheme = uri.scheme?.lowercase() ?: return false

        if (scheme == "data" || scheme == "blob" || scheme == "about") return true
        if (scheme != "https" || uri.userInfo != null || !(uri.port == -1 || uri.port == 443)) return false
        val host = uri.host?.lowercase()?.trimEnd('.') ?: return false
        return host == "hejto.pl" || host.endsWith(".hejto.pl") || host in extraAllowedHosts
    }
}
