package pl.hejtownik.android.editor

import android.content.Context

interface DraftPersistence {
    fun load(key: String): String?
    fun save(key: String, text: String)
    fun clear(key: String)
    fun clearAll()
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
        val edit = prefs.edit().putString(key, text.take(MAX_STORED)).putLong(STAMP + key, System.currentTimeMillis())

        val stamps = prefs.all.keys.filter { !it.startsWith(STAMP) && it != key }.associateWith { prefs.getLong(STAMP + it, 0L) }
        for (old in draftsToDrop(stamps + (key to Long.MAX_VALUE), MAX_DRAFTS)) edit.remove(old).remove(STAMP + old)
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

class InMemoryDraftPersistence : DraftPersistence {
    private val map = LinkedHashMap<String, String>()
    override fun load(key: String): String? = map[key]
    override fun save(key: String, text: String) {
        if (text.isEmpty()) map.remove(key) else map[key] = text
    }
    override fun clear(key: String) {
        map.remove(key)
    }
    override fun clearAll() = map.clear()
}
