package pl.hejtownik.android.editor

const val MAX_POST_DRAFTS: Int = 10

private const val SLOT_PREFIX = "post:"
private val slotKey = Regex("^post:(\\d{1,2})(?::(title|link|flags))?$")

private const val OLD_TITLE_KEY = "post:title"
private const val OLD_LINK_KEY = "post:link"

fun postDraftKey(id: String): String = "$SLOT_PREFIX$id"

fun postDraftTitleKey(id: String): String = "$SLOT_PREFIX$id:title"

fun postDraftLinkKey(id: String): String = "$SLOT_PREFIX$id:link"

fun postDraftFlagsKey(id: String): String = "$SLOT_PREFIX$id:flags"

fun postDraftSlot(key: String): String? = slotKey.matchEntire(key)?.groupValues?.get(1)

fun isPostDraftKey(key: String): Boolean = key == POST_DRAFT_KEY || key.startsWith(SLOT_PREFIX)

data class PostDraftFlags(val link: Boolean, val nsfw: Boolean) {
    fun encode(): String = listOfNotNull("link".takeIf { link }, "nsfw".takeIf { nsfw }).joinToString(",")

    companion object {
        fun decode(stored: String?): PostDraftFlags {
            val parts = stored.orEmpty().split(',')
            return PostDraftFlags(link = "link" in parts, nsfw = "nsfw" in parts)
        }
    }
}

private val reservations = java.util.WeakHashMap<DraftPersistence, MutableMap<String, Any>>()

sealed interface NewPostEntry {
    data object Blank : NewPostEntry

    data class Ask(val count: Int, val only: String?, val full: Boolean) : NewPostEntry
}

class PostDrafts(private val store: DraftPersistence) {

    fun migrate() {
        val entries = store.entries()
        val old = entries.filter { it.key == POST_DRAFT_KEY || it.key == OLD_TITLE_KEY || it.key == OLD_LINK_KEY }
        if (old.isEmpty()) return
        val byKey = entries.associateBy { it.key }
        fun target(draft: StoredDraft, id: String) = when (draft.key) {
            POST_DRAFT_KEY -> postDraftKey(id)
            OLD_TITLE_KEY -> postDraftTitleKey(id)
            else -> postDraftLinkKey(id)
        }
        val copy = ids().firstOrNull { id ->
            val pairs = old.map { it to byKey[target(it, id)] }
            pairs.any { (from, into) -> into != null && into.text == from.text && into.writtenAt == from.writtenAt } &&
                pairs.all { (from, into) -> into == null || (into.text == from.text && into.writtenAt == from.writtenAt) }
        }
        val id = copy ?: freeId() ?: return
        for (draft in old) store.restore(target(draft, id), draft.text, draft.writtenAt)
        old.firstOrNull { it.key == OLD_LINK_KEY }?.let { link -> store.restore(postDraftFlagsKey(id), PostDraftFlags(link = true, nsfw = false).encode(), link.writtenAt) }
        old.forEach { store.clear(it.key) }
    }

    fun ids(): List<String> =
        store.entries().filterNot { it.key.endsWith(":flags") }.mapNotNull { postDraftSlot(it.key) }.distinct().sortedBy { it.toInt() }

    fun isFull(): Boolean = ids().size >= MAX_POST_DRAFTS

    fun freeId(): String? = synchronized(reservations) { lowestFree(held()) }

    fun claim(): String? = synchronized(reservations) {
        val id = lowestFree(held()) ?: return null
        holders().put(id, owner)
        id
    }

    fun reserve(id: String): Boolean = synchronized(reservations) {
        val current = holders().getOrPut(id) { owner }
        current === owner
    }

    fun release(id: String) {
        synchronized(reservations) {
            val map = reservations[store] ?: return
            if (map[id] === owner) map.remove(id)
        }
    }

    fun isStored(id: String): Boolean {
        val stored = store.entries().mapTo(mutableSetOf()) { it.key }
        return keysOf(id).any { it in stored }
    }

    fun isTaken(id: String): Boolean = isStored(id) || synchronized(reservations) { reservations[store]?.containsKey(id) == true }

    private val owner = Any()

    private fun holders(): MutableMap<String, Any> = reservations.getOrPut(store) { mutableMapOf() }

    private fun held(): Set<String> = ids().toSet() + reservations[store]?.keys.orEmpty()

    private fun lowestFree(used: Set<String>): String? = (1..MAX_POST_DRAFTS).map(Int::toString).firstOrNull { it !in used }

    fun keysOf(id: String): List<String> = listOf(postDraftKey(id), postDraftTitleKey(id), postDraftLinkKey(id), postDraftFlagsKey(id))

    fun clear(id: String) {
        keysOf(id).forEach(store::clear)
    }

    fun entry(): NewPostEntry {
        migrate()
        val ids = ids()
        return if (ids.isEmpty()) NewPostEntry.Blank else NewPostEntry.Ask(count = ids.size, only = ids.singleOrNull(), full = ids.size >= MAX_POST_DRAFTS)
    }
}
