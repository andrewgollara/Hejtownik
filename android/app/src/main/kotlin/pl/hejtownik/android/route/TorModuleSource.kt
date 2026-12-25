package pl.hejtownik.android.route

import android.content.Context
import pl.hejtownik.android.BuildConfig
import pl.hejtownik.android.settings.REPOSITORY_URL
import pl.hejtownik.tor.TorModulePin
import pl.hejtownik.tor.TorModulePinTable
import pl.hejtownik.tor.TorModulePins
import pl.hejtownik.tor.TorModuleStore
import java.io.File

object TorModuleSource {
    val releaseBaseUrl: String = "$REPOSITORY_URL/releases/download/v${BuildConfig.VERSION_NAME}"

    fun baseUrl(override: String? = debugBaseUrlOverride()): String =
        override?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() } ?: releaseBaseUrl

    fun assetUrl(pin: TorModulePin, table: TorModulePinTable = TorModulePins.table, override: String? = debugBaseUrlOverride()): String =
        baseUrl(override) + "/" + table.assetName(pin.abi)
}

fun torModuleStore(context: Context): TorModuleStore =
    TorModuleStore(File(context.noBackupFilesDir, "tor-module"), TorModulePins.table.moduleVersion)

fun torDataDir(context: Context): File = File(context.noBackupFilesDir, "tor")
