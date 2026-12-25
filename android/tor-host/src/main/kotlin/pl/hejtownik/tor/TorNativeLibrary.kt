package pl.hejtownik.tor

import java.io.File

sealed interface TorNativeLoad {
    data object Loaded : TorNativeLoad

    data object Missing : TorNativeLoad

    data object WrongLength : TorNativeLoad

    data object WrongDigest : TorNativeLoad

    data object NotReadOnly : TorNativeLoad

    data class LinkFailed(val message: String?) : TorNativeLoad
}

class TorNativeLoader(private val loader: Loader = Loader { System.load(it) }) {
    fun interface Loader {
        fun load(absolutePath: String)
    }

    @Volatile
    var isLoaded: Boolean = false
        private set

    @Synchronized
    fun load(file: File, pin: TorModulePin): TorNativeLoad {
        if (!file.isFile) return TorNativeLoad.Missing
        if (file.length() != pin.size) return TorNativeLoad.WrongLength
        if (!TorModuleStore.markReadOnly(file)) return TorNativeLoad.NotReadOnly
        if (TorModuleStore.sha256Hex(file) != pin.sha256) return TorNativeLoad.WrongDigest
        if (isLoaded) return TorNativeLoad.Loaded
        return try {
            loader.load(file.canonicalPath)
            isLoaded = true
            TorNativeLoad.Loaded
        } catch (e: UnsatisfiedLinkError) {
            TorNativeLoad.LinkFailed(e.message)
        }
    }

    fun requireLoaded() {
        if (!isLoaded) throw UnsatisfiedLinkError("the Tor module was not loaded through TorNativeLibrary.load (verification first, then System.load)")
    }
}

object TorNativeLibrary {
    private val instance = TorNativeLoader()

    fun load(file: File, pin: TorModulePin): TorNativeLoad = instance.load(file, pin)

    @JvmStatic
    fun requireLoaded() = instance.requireLoaded()
}
