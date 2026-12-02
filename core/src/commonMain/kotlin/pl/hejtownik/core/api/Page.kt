package pl.hejtownik.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import pl.hejtownik.core.model.LenientListSerializer

@Serializable
data class Page<T>(
    val page: Int,
    val limit: Int,
    val pages: Int,
    val total: Int,
    @SerialName("_embedded") internal val embedded: Embedded<T>,
) {
    val items: List<T> get() = embedded.items
    val hasNext: Boolean get() = page < pages
}

@Serializable
data class Embedded<T>(@Serializable(with = LenientListSerializer::class) val items: List<T> = emptyList())
