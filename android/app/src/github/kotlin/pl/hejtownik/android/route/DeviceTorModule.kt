package pl.hejtownik.android.route

import pl.hejtownik.tor.TorModuleCheck
import pl.hejtownik.tor.TorModulePinTable
import pl.hejtownik.tor.TorModuleStore
import java.io.File

class DeviceTorModule(
    private val store: TorModuleStore,
    private val table: TorModulePinTable,
    private val supportedAbis: List<String>,
    private val dataDir: File,
) : TorModuleInventory {

    override val pinnedSize: Long? get() = table.forDevice(supportedAbis)?.size

    override fun inspect(): TorModuleOnDisk {
        val pin = table.forDevice(supportedAbis) ?: return TorModuleOnDisk.UnsupportedPhone
        return when (store.check(pin)) {
            TorModuleCheck.Ok -> TorModuleOnDisk.Present
            TorModuleCheck.WrongLength, TorModuleCheck.WrongDigest -> TorModuleOnDisk.Damaged
            TorModuleCheck.Missing -> if (olderVersions().isNotEmpty()) TorModuleOnDisk.Outdated else TorModuleOnDisk.Absent
        }
    }

    override fun removeAll(): Boolean {
        val module = store.remove()
        otherVersionDirs().forEach { deleteTree(it) }
        deleteTree(dataDir)

        store.root.takeIf { it.isDirectory && it.list().isNullOrEmpty() }?.delete()
        return module && !store.moduleDir.exists() && otherVersionDirs().isEmpty() && !dataDir.exists()
    }

    private fun olderVersions(): List<File> = otherVersionDirs().filter { File(it, TorModuleStore.LIBRARY_NAME).exists() }

    private fun otherVersionDirs(): List<File> = store.root.listFiles { f -> f.isDirectory && f.name != store.moduleVersion }.orEmpty().toList()
}
