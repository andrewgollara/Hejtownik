package pl.hejtownik.core.model

import kotlinx.serialization.Serializable

@Serializable
data class ImageRef(
    @Serializable(with = EmptyArrayAsEmptyMap::class) val urls: Map<String, String> = emptyMap(),
    val uuid: String? = null,
    val type: String? = null,
    val position: Int? = null,
) {

    fun smallest(): String? = sized().firstOrNull()?.url ?: anyUrl()

    fun largest(): String? = sized().lastOrNull()?.url ?: anyUrl()

    fun bestFor(minWidth: Int): String? {
        val variants = sized()
        return variants.firstOrNull { it.width >= minWidth }?.url ?: variants.lastOrNull()?.url ?: anyUrl()
    }

    private fun anyUrl(): String? = urls.values.firstOrNull()

    private fun sized(): List<Variant> = urls
        .mapNotNull { (key, url) -> parseSize(key)?.let { (width, height) -> Variant(width, height, url) } }
        .sortedWith(compareBy({ it.width }, { it.height }))

    private class Variant(val width: Int, val height: Int, val url: String)

    private fun parseSize(key: String): Pair<Int, Int>? {
        val width = key.substringBefore('x', "").toIntOrNull() ?: return null
        val height = key.substringAfter('x', "").toIntOrNull() ?: return null
        return width to height
    }
}
