package pl.hejtownik.tor

object TorRunnerRegistry {
    @Volatile
    private var probe: TorProbe? = null

    @Volatile
    private var shutdown: (() -> Unit)? = null

    @Volatile
    private var stopped: (() -> Unit)? = null

    fun attach(probe: TorProbe, shutdown: () -> Unit) {
        this.probe = probe
        this.shutdown = shutdown
    }

    fun detach() {
        probe = null
        shutdown = null
        stopped?.invoke()
    }

    fun onRunnerStopped(listener: (() -> Unit)?) {
        stopped = listener
    }

    fun info(key: String): String? = probe?.info(key)

    val hasRunner: Boolean get() = probe != null

    fun requestShutdown() {
        try {
            shutdown?.invoke()
        } catch (_: Exception) {

        }
    }
}
