package pl.hejtownik.android.editor

enum class DraftKind { NewPost, Comment, PostEdit }

data class DraftRow(val id: String, val kind: DraftKind, val slug: String?, val preview: String, val writtenAt: Long, val keys: List<String>) {
    val postSlot: String? get() = if (kind == DraftKind.NewPost) postDraftSlot(id) else null

    override fun toString(): String = "DraftRow(id=$id, kind=$kind, writtenAt=$writtenAt)"
}

private const val MAX_PREVIEW = 160
private val commentPrefix = commentDraftKey("")
private val editTextPrefix = postEditDraftKey("")
private val editTitlePrefix = postEditTitleKey("")

fun draftPreview(text: String): String = text.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty().take(MAX_PREVIEW)

fun readableSlug(slug: String): String =
    slug.replace('-', ' ').replace('_', ' ').trim().replaceFirstChar { it.titlecase() }

fun draftRows(stored: List<StoredDraft>): List<DraftRow> {
    val texts = stored.associateBy { it.key }
    val rows = ArrayList<DraftRow>()
    val slots = stored.mapNotNull { postDraftSlot(it.key) }.distinct().filter { id -> stored.any { postDraftSlot(it.key) == id && !it.key.endsWith(":flags") } }
    for (id in slots) {
        val parts = listOf(postDraftKey(id), postDraftTitleKey(id), postDraftLinkKey(id), postDraftFlagsKey(id)).mapNotNull(texts::get)
        val text = texts[postDraftKey(id)]?.text.orEmpty()
        val title = texts[postDraftTitleKey(id)]?.text.orEmpty()
        val link = texts[postDraftLinkKey(id)]?.text.orEmpty()
        val preview = draftPreview(text).ifEmpty { draftPreview(title) }.ifEmpty { draftPreview(link) }
        rows += DraftRow(postDraftKey(id), DraftKind.NewPost, null, preview, parts.maxOf { it.writtenAt }, parts.map { it.key })
    }
    for (draft in stored) {
        val key = draft.key
        when {
            key == POST_DRAFT_KEY -> rows += DraftRow(key, DraftKind.NewPost, null, draftPreview(draft.text), draft.writtenAt, listOf(key))
            key.startsWith(commentPrefix) && key.length > commentPrefix.length ->
                rows += DraftRow(key, DraftKind.Comment, key.removePrefix(commentPrefix), draftPreview(draft.text), draft.writtenAt, listOf(key))
            key.startsWith(editTextPrefix) && key.length > editTextPrefix.length -> {
                val slug = key.removePrefix(editTextPrefix)
                val title = texts[postEditTitleKey(slug)]
                val keys = listOfNotNull(key, title?.key)
                rows += DraftRow(key, DraftKind.PostEdit, slug, draftPreview(draft.text).ifEmpty { draftPreview(title?.text.orEmpty()) }, maxOf(draft.writtenAt, title?.writtenAt ?: 0L), keys)
            }
            key.startsWith(editTitlePrefix) && key.length > editTitlePrefix.length -> {
                val slug = key.removePrefix(editTitlePrefix)
                if (postEditDraftKey(slug) !in texts) rows += DraftRow(postEditDraftKey(slug), DraftKind.PostEdit, slug, draftPreview(draft.text), draft.writtenAt, listOf(key))
            }
        }
    }
    return rows.sortedWith(compareByDescending<DraftRow> { it.writtenAt }.thenBy { it.id })
}
