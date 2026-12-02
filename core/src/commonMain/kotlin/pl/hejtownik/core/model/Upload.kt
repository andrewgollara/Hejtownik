package pl.hejtownik.core.model

import kotlinx.serialization.Serializable

@Serializable
data class UploadedImage(
    val uuid: String,
    val type: String? = null,
    @Serializable(with = EmptyArrayAsEmptyMap::class) val urls: Map<String, String> = emptyMap(),
)
