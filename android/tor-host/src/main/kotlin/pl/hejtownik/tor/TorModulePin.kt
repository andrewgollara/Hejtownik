package pl.hejtownik.tor

object TorModuleLimits {
    const val ABSOLUTE_CEILING_BYTES: Long = 32L * 1024 * 1024
}

data class TorModulePin(val abi: String, val sha256: String, val size: Long) {
    init {
        require(ABI_NAME.matches(abi)) { "not an ABI name: '$abi'" }
        require(SHA256_HEX.matches(sha256)) { "not a lowercase SHA-256 in hex: '$sha256'" }
        require(size in 1..TorModuleLimits.ABSOLUTE_CEILING_BYTES) { "size $size is outside 1..${TorModuleLimits.ABSOLUTE_CEILING_BYTES}" }
    }

    private companion object {
        val ABI_NAME = Regex("[a-z0-9][a-z0-9_-]*")
        val SHA256_HEX = Regex("[0-9a-f]{64}")
    }
}

class TorModulePinTable(val moduleVersion: String, val pins: List<TorModulePin>) {
    init {
        require(moduleVersion.isNotBlank()) { "no module version" }
        require(pins.isNotEmpty()) { "no pins" }
        require(pins.map { it.abi }.toSet().size == pins.size) { "an ABI is pinned twice" }
    }

    fun forAbi(abi: String): TorModulePin? = pins.firstOrNull { it.abi == abi }

    fun forDevice(supportedAbis: List<String>): TorModulePin? = supportedAbis.firstNotNullOfOrNull { forAbi(it) }

    fun assetName(abi: String): String = "hejtownik-tor-$moduleVersion-$abi.so"

    fun checksumName(abi: String): String = "hejtownik-tor-$moduleVersion-$abi.sha256"
}
