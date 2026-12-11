package pl.hejtownik.android.tinder

enum class SwipeDecision { Match, Pass }

data class Swipe(val username: String, val decision: SwipeDecision)

data class TinderState(
    val account: String? = null,
    val swipes: List<Swipe> = emptyList(),
) {
    val matches: List<String> get() = swipes.filter { it.decision == SwipeDecision.Match }.map { it.username }
    val passes: List<String> get() = swipes.filter { it.decision == SwipeDecision.Pass }.map { it.username }
    val lastSwipe: Swipe? get() = swipes.lastOrNull()

    fun isDecided(username: String): Boolean = swipes.any { it.username.equals(username, ignoreCase = true) }

    fun withSwipe(username: String, decision: SwipeDecision): TinderState {
        val kept = swipes.filterNot { it.username.equals(username, ignoreCase = true) } + Swipe(username, decision)
        return copy(swipes = kept.takeLast(MAX_SWIPES))
    }

    fun withoutLastSwipe(): TinderState = if (swipes.isEmpty()) this else copy(swipes = swipes.dropLast(1))

    fun withoutSwipe(username: String): TinderState = copy(swipes = swipes.filterNot { it.username.equals(username, ignoreCase = true) })

    fun withoutPasses(): TinderState = copy(swipes = swipes.filter { it.decision == SwipeDecision.Match })

    fun forAccount(name: String?): TinderState = if (account.equals(name, ignoreCase = true)) this else TinderState(account = name)

    override fun toString(): String = "TinderState(swipes=${swipes.size})"

    companion object {
        const val MAX_SWIPES = 500
    }
}
