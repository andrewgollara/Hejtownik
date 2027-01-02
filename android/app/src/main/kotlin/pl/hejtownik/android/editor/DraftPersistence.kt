package pl.hejtownik.android.editor

import android.content.Context

interface DraftPersistence {
    fun load(key: String): String?
    fun save(key: String, text: String)
    fun clear(key: String)
    fun clearAll()

    fun entries(): List<StoredDraft>

    fun restore(key: String, text: String, writtenAt: Long)
}

data class StoredDraft(val key: String, val text: String, val writtenAt: Long) {
    override fun toString(): String = "StoredDraft(key=$key, writtenAt=$writtenAt)"
}

const val MAX_DRAFTS: Int = 50

fun draftsToDrop(writtenAt: Map<String, Long>, max: Int): List<String> =
    if (writtenAt.size <= max) emptyList() else writtenAt.entries.sortedBy { it.value }.take(writtenAt.size - max).map { it.key }

fun commentDraftKey(slug: String): String = "comment:$slug"

const val POST_DRAFT_KEY: String = "post"

fun postEditDraftKey(slug: String): String = "post-edit:$slug"

fun postEditTitleKey(slug: String): String = "post-edit-title:$slug"

class PreferencesDraftPersistence(context: Context) : DraftPersistence {
    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    override fun load(key: String): String? = prefs.getString(key, null)?.takeIf { it.isNotEmpty() }

    override fun save(key: String, text: String) {
        if (text.isEmpty()) {
            clear(key)
            return
        }
        write(key, text, System.currentTimeMillis(), rank = Long.MAX_VALUE)
    }

    override fun restore(key: String, text: String, writtenAt: Long) {
        if (text.isNotEmpty()) write(key, text, writtenAt, rank = writtenAt)
    }

    override fun entries(): List<StoredDraft> =
        prefs.all.mapNotNull { (key, value) ->
            if (key.startsWith(STAMP) || value !is String || value.isEmpty()) null else StoredDraft(key, value, prefs.getLong(STAMP + key, 0L))
        }

    private fun write(key: String, text: String, stamp: Long, rank: Long) {
        val edit = prefs.edit().putString(key, text.take(MAX_STORED)).putLong(STAMP + key, stamp)

        val stamps = prefs.all.keys.filter { !it.startsWith(STAMP) && it != key && !isPostDraftKey(it) }.associateWith { prefs.getLong(STAMP + it, 0L) }
        val ranked = if (isPostDraftKey(key)) stamps else stamps + (key to rank)
        for (old in draftsToDrop(ranked, MAX_DRAFTS)) edit.remove(old).remove(STAMP + old)
        edit.apply()
    }

    override fun clear(key: String) {
        prefs.edit().remove(key).remove(STAMP + key).apply()
    }

    override fun clearAll() {
        prefs.edit().clear().apply()
    }

    private companion object {
        const val FILE = "editor_drafts"
        const val STAMP = "t:"
        const val MAX_STORED = 20_000
    }
}

class InMemoryDraftPersistence(private val clock: () -> Long = System::currentTimeMillis) : DraftPersistence {
    private val map = LinkedHashMap<String, String>()
    private val stamps = HashMap<String, Long>()
    override fun load(key: String): String? = map[key]
    override fun save(key: String, text: String) {
        if (text.isEmpty()) {
            clear(key)
        } else {
            map[key] = text
            stamps[key] = clock()
        }
    }
    override fun restore(key: String, text: String, writtenAt: Long) {
        if (text.isEmpty()) return
        map[key] = text
        stamps[key] = writtenAt
    }
    override fun entries(): List<StoredDraft> = map.map { (key, text) -> StoredDraft(key, text, stamps[key] ?: 0L) }
    override fun clear(key: String) {
        map.remove(key)
        stamps.remove(key)
    }
    override fun clearAll() {
        map.clear()
        stamps.clear()
    }
}
