package pl.hejtownik.android.route

import android.content.Context
import android.os.Build
import pl.hejtownik.android.BuildConfig
import pl.hejtownik.tor.TorModuleInstall
import pl.hejtownik.tor.TorModulePinTable
import pl.hejtownik.tor.TorModulePins
import pl.hejtownik.tor.TorModuleStore
import java.io.File

internal fun debugBaseUrlOverride(): String? = BuildConfig.TOR_MODULE_BASE_URL.takeIf { it.isNotBlank() }

const val TOR_MODULE_IMPORT_DIR = "tor-module-import"

const val TOR_MODULE_IMPORT_RESULT = "result.txt"

fun importStagedTorModule(context: Context) {

    if (android.app.Application.getProcessName() != context.packageName) return
    val dir = File(context.filesDir, TOR_MODULE_IMPORT_DIR)
    if (!File(dir, "libtor.so").isFile) return
    Thread({ importFromLocalFile(dir, torModuleStore(context), TorModulePins.table, Build.SUPPORTED_ABIS.toList()) }, "tor-module-import").start()
}

internal fun importFromLocalFile(dir: File, store: TorModuleStore, table: TorModulePinTable, supportedAbis: List<String>): String {
    val staged = File(dir, "libtor.so")
    val outcome = run {
        val pin = table.forDevice(supportedAbis) ?: return@run "UnsupportedAbi"
        val result = try {
            staged.inputStream().use { store.install(pin, it) }
        } catch (e: java.io.IOException) {
            TorModuleInstall.Failed(e)
        }
        when (result) {
            is TorModuleInstall.Installed -> "Installed"
            else -> result::class.simpleName ?: "Failed"
        }
    }
    staged.delete()
    File(dir, TOR_MODULE_IMPORT_RESULT).writeText(outcome + "\n")
    return outcome
}
