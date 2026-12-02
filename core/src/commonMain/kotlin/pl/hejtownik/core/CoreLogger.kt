package pl.hejtownik.core

fun interface CoreLogger {
    fun log(message: String)

    companion object {
        val None: CoreLogger = CoreLogger { }
    }
}
