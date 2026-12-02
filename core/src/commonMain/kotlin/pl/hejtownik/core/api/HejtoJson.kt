package pl.hejtownik.core.api

import kotlinx.serialization.json.Json

object HejtoJson {
    val default: Json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        explicitNulls = false
        isLenient = false
    }
}
