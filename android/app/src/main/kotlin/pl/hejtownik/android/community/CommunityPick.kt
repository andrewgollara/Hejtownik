package pl.hejtownik.android.community

import pl.hejtownik.core.model.Community

data class CommunityPick(
    val slug: String,
    val name: String,
    val postTypes: List<String> = emptyList(),
) {

    fun accepts(type: String): Boolean = postTypes.isEmpty() || postTypes.any { it.equals(type, ignoreCase = true) }

    companion object {
        private val SlugPattern = Regex("[A-Za-z0-9_-]+")

        const val MAX_NAME_LENGTH = 100

        fun isValidSlug(slug: String): Boolean = SlugPattern.matches(slug)

        fun from(community: Community): CommunityPick? =
            community.slug.takeIf(::isValidSlug)?.let { CommunityPick(it, community.name.ifBlank { it }, community.postTypes) }
    }
}

private const val RECORD_SEPARATOR = '\n'
private const val FIELD_SEPARATOR = '\t'
private const val LIST_SEPARATOR = ','

internal fun List<CommunityPick>.encodePicks(): String = joinToString(RECORD_SEPARATOR.toString()) { it.encode() }

internal fun CommunityPick.encode(): String {
    val cleanName = name.map { if (it == RECORD_SEPARATOR || it == FIELD_SEPARATOR || it == '\r') ' ' else it }.joinToString("").trim().take(CommunityPick.MAX_NAME_LENGTH)
    val types = postTypes.filter { it.isNotBlank() && LIST_SEPARATOR !in it && FIELD_SEPARATOR !in it && RECORD_SEPARATOR !in it }
    return listOf(slug, cleanName, types.joinToString(LIST_SEPARATOR.toString())).joinToString(FIELD_SEPARATOR.toString())
}

internal fun decodePicks(text: String?): List<CommunityPick> =
    text.orEmpty().split(RECORD_SEPARATOR).mapNotNull { decodePick(it) }.distinctBy { it.slug }

internal fun decodePick(line: String?): CommunityPick? {
    if (line.isNullOrBlank()) return null
    val parts = line.split(FIELD_SEPARATOR)
    val slug = parts.getOrNull(0)?.trim().orEmpty()
    if (!CommunityPick.isValidSlug(slug)) return null
    val name = parts.getOrNull(1)?.trim().orEmpty().ifEmpty { slug }.take(CommunityPick.MAX_NAME_LENGTH)
    val types = parts.getOrNull(2).orEmpty().split(LIST_SEPARATOR).map { it.trim() }.filter { it.isNotEmpty() }
    return CommunityPick(slug, name, types)
}

const val MAX_RECENT_COMMUNITIES = 5

fun List<CommunityPick>.withRecent(pick: CommunityPick): List<CommunityPick> =
    (listOf(pick) + filterNot { it.slug == pick.slug }).take(MAX_RECENT_COMMUNITIES)
