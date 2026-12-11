package pl.hejtownik.android.tinder

object TinderDeck {

    fun remaining(people: List<TinderCard>, state: TinderState, front: String? = null): List<TinderCard> {
        val seen = HashSet<String>()
        val left = people.filter { !state.isDecided(it.username) && seen.add(it.username.lowercase()) }
        val first = front?.let { name -> left.firstOrNull { it.username.equals(name, ignoreCase = true) } } ?: return left
        return listOf(first) + (left - first)
    }
}
