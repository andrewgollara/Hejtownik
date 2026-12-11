package pl.hejtownik.android.editor

import pl.hejtownik.android.feed.httpsOrNull
import pl.hejtownik.core.model.UserSummary

data class KnownPerson(val name: String, val avatarUrl: String? = null, val rank: String? = null)

class KnownPeople(private val capacity: Int = DEFAULT_CAPACITY) {
    private val people = LinkedHashMap<String, KnownPerson>()

    @Synchronized
    fun note(person: KnownPerson) {
        if (person.name.isBlank()) return
        val key = person.name.lowercase()
        people.remove(key)
        people[key] = person
        while (people.size > capacity) people.remove(people.keys.first())
    }

    @Synchronized
    fun noteAll(list: Iterable<KnownPerson>) = list.forEach(::note)

    @Synchronized
    fun matching(query: String, limit: Int): List<KnownPerson> {
        val needle = query.lowercase()
        if (needle.isEmpty()) return emptyList()
        val recent = people.values.reversed()
        val starting = recent.filter { it.name.lowercase().startsWith(needle) }
        val containing = recent.filter { !it.name.lowercase().startsWith(needle) && it.name.lowercase().contains(needle) }
        return (starting + containing).take(limit)
    }

    @Synchronized
    fun clear() = people.clear()

    companion object {
        const val DEFAULT_CAPACITY = 300
    }
}

fun KnownPeople.noteUser(user: UserSummary) =
    note(KnownPerson(user.username, user.avatar?.bestFor(AVATAR_WIDTH)?.httpsOrNull(), user.rank))

private const val AVATAR_WIDTH = 100
