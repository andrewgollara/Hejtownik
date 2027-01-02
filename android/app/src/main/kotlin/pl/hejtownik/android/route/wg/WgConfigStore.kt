package pl.hejtownik.android.route.wg

import pl.hejtownik.core.auth.SecretStore

sealed interface WgLoad {
    data object Missing : WgLoad

    data object Invalid : WgLoad

    class Loaded(val config: WgConfig) : WgLoad {
        override fun toString(): String = "Loaded(redacted)"
    }
}

class WgConfigStore(private val secrets: SecretStore) {

    suspend fun load(): WgLoad {
        val stored = secrets.read(KEY) ?: return WgLoad.Missing
        return when (val parsed = WgConfigParser.parse(stored)) {
            is WgParse.Valid -> WgLoad.Loaded(parsed.config)
            is WgParse.Rejected -> WgLoad.Invalid
        }
    }

    suspend fun rejection(): WgReject? = secrets.read(KEY)?.let { (WgConfigParser.parse(it) as? WgParse.Rejected)?.reject }

    suspend fun save(config: WgConfig): Boolean {
        val text = config.canonicalText()
        secrets.write(KEY, text)
        return secrets.read(KEY) == text
    }

    suspend fun delete() = secrets.remove(KEY)

    companion object {
        const val KEY = "route.wg.config"
    }
}
