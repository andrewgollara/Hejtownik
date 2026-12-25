package pl.hejtownik.android.stats

import androidx.annotation.StringRes
import pl.hejtownik.android.R
import pl.hejtownik.android.nav.cleanUsernameOrNull
import pl.hejtownik.core.route.RouteMode
import pl.hejtownik.core.stats.ChallengeCatalogue

object StatsLinks {
    private const val SITE = "https://hejtostats.pl"

    val home: String = "$SITE/"

    fun ranking(tag: String): String? = ChallengeCatalogue.byTag(tag)?.let { "$SITE/${it.routeSegment}" }

    fun addEntry(tag: String): String? = ChallengeCatalogue.byTag(tag)?.let { SITE + it.addPath }

    fun user(name: String): String? = cleanUsernameOrNull(name)?.let { "$SITE/stats/user/$it" }

    @StringRes
    fun leaveQuestion(mode: RouteMode): Int = when (mode) {
        RouteMode.Off -> R.string.stats_leave_off
        RouteMode.Tor -> R.string.route_leave_link
        RouteMode.WireGuard -> R.string.stats_leave_wireguard
        RouteMode.Proxy -> R.string.stats_leave_proxy
    }
}
