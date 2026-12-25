package pl.hejtownik.tor

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.util.Log
import org.torproject.jni.TorService
import java.io.File

class TorRunnerService : TorService() {
    private val torDir: File by lazy { TorFiles.dataDir(noBackupFilesDir).also { it.mkdirs() } }

    private val redirectedContext: Context by lazy {
        object : ContextWrapper(super@TorRunnerService.getApplicationContext()) {
            override fun getDir(name: String, mode: Int): File = this@TorRunnerService.getDir(name, mode)
        }
    }

    override fun getDir(name: String, mode: Int): File = if (name == UPSTREAM_DIR_NAME) torDir else super.getDir(name, mode)

    override fun getCacheDir(): File = File(torDir, "cache").also { it.mkdirs() }

    override fun getApplicationContext(): Context = redirectedContext

    override fun onCreate() {
        try {
            getTorrc(this).writeText(TorConfig.torrc())
        } catch (e: Exception) {

            Log.e(TAG, "cannot write the torrc: ${e.javaClass.simpleName}")
            TorRunnerRegistry.detach()
            stopSelf()
            return
        }
        TorRunnerRegistry.attach(
            probe = TorProbe { key -> getInfo(key) },
            shutdown = { getTorControlConnection()?.shutdownTor(SIGNAL_SHUTDOWN) },
        )
        super.onCreate()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_NOT_STICKY

    override fun onDestroy() {
        TorRunnerRegistry.detach()
        super.onDestroy()
    }

    private companion object {
        const val TAG = "TorRunnerService"

        const val UPSTREAM_DIR_NAME = "TorService"
    }
}
