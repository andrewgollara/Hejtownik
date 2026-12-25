package pl.hejtownik.tor

object TorConfig {
    const val MAX_CIRCUIT_DIRTINESS_SECONDS = 1800

    fun torrc(): String = buildString {
        appendLine("# Written by Hejtownik before every start of tor; changes are overwritten.")
        appendLine("SocksPort 127.0.0.1:auto")
        appendLine("HTTPTunnelPort 127.0.0.1:auto")
        appendLine("ClientOnly 1")
        appendLine("SafeLogging 1")
        appendLine("AvoidDiskWrites 1")
        appendLine("MaxCircuitDirtiness $MAX_CIRCUIT_DIRTINESS_SECONDS")
    }
}
