package pl.hejtownik.tor

object TorProcess {
    const val MANIFEST_NAME = ":tor"

    fun isTorProcess(processName: String?): Boolean = processName != null && processName.endsWith(MANIFEST_NAME)
}

object TorHostComponents {
    const val HOST_CLASS = "pl.hejtownik.tor.TorHostService"
    const val RUNNER_CLASS = "pl.hejtownik.tor.TorRunnerService"
}
