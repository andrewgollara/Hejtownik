package pl.hejtownik.android.tinder

enum class SwipeDecision { Match, Pass }

data class Swipe(val username: String, val decision: SwipeDecision)

data class MatchRecord(
    val username: String,
    val avatarUrl: String?,
    val rank: String?,
    val chips: List<String>,
    val matchedAtMillis: Long,
) {
    override fun toString(): String = "MatchRecord"
}

object TinderConsent {
    const val CURRENT_VERSION = 1
}

data class TinderState(
    val account: String? = null,
    val enabled: Boolean = false,
    val consentVersion: Int = 0,
    val swipes: List<Swipe> = emptyList(),
    val matches: List<MatchRecord> = emptyList(),
    val excludedWords: List<String> = emptyList(),
) {
    val active: Boolean get() = enabled && consentVersion == TinderConsent.CURRENT_VERSION

    val passes: List<String> get() = swipes.filter { it.decision == SwipeDecision.Pass }.map { it.username }
    val matchNames: List<String> get() = swipes.filter { it.decision == SwipeDecision.Match }.map { it.username }
    val lastSwipe: Swipe? get() = swipes.lastOrNull()

    fun isDecided(username: String): Boolean = swipes.any { it.username.equals(username, ignoreCase = true) }

    fun withSwipe(username: String, decision: SwipeDecision): TinderState {
        val kept = swipes.filterNot { it.username.equals(username, ignoreCase = true) } + Swipe(username, decision)
        return copy(swipes = kept.takeLast(MAX_SWIPES))
    }

    fun withMatch(record: MatchRecord): TinderState =
        copy(matches = (matches.filterNot { it.username.equals(record.username, ignoreCase = true) } + record).takeLast(MAX_MATCHES))

    fun withoutLastSwipe(): TinderState {
        val last = swipes.lastOrNull() ?: return this
        return copy(swipes = swipes.dropLast(1), matches = matches.filterNot { it.username.equals(last.username, ignoreCase = true) && last.decision == SwipeDecision.Match })
    }

    fun withoutPerson(username: String): TinderState = copy(
        swipes = swipes.filterNot { it.username.equals(username, ignoreCase = true) },
        matches = matches.filterNot { it.username.equals(username, ignoreCase = true) },
    )

    fun withoutSwipe(username: String): TinderState = withoutPerson(username)

    fun withoutPasses(): TinderState = copy(swipes = swipes.filter { it.decision == SwipeDecision.Match })

    fun withExcludedWord(stem: String): TinderState =
        if (stem in excludedWords) this else copy(excludedWords = (excludedWords + stem).takeLast(MAX_EXCLUDED))

    fun withoutExpiredMatches(nowMillis: Long): TinderState {
        val kept = matches.filter { nowMillis - it.matchedAtMillis <= MATCH_TTL_MILLIS }
        if (kept.size == matches.size) return this
        val names = kept.map { it.username.lowercase() }.toSet()
        return copy(
            matches = kept,
            swipes = swipes.filterNot { it.decision == SwipeDecision.Match && it.username.lowercase() !in names },
        )
    }

    fun withoutData(): TinderState = copy(swipes = emptyList(), matches = emptyList(), excludedWords = emptyList())

    fun forAccount(name: String?): TinderState = if (account.equals(name, ignoreCase = true)) this else TinderState(account = name)

    val hasData: Boolean get() = swipes.isNotEmpty() || matches.isNotEmpty() || excludedWords.isNotEmpty()

    override fun toString(): String = "TinderState(enabled=$enabled, swipes=${swipes.size}, matches=${matches.size})"

    companion object {
        const val MAX_SWIPES = 500
        const val MAX_MATCHES = 200
        const val MAX_EXCLUDED = 100
        const val MATCH_TTL_MILLIS = 90L * 24 * 60 * 60 * 1000
    }
}
