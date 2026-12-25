package pl.hejtownik.tor

import java.io.File

object TorFiles {
    fun moduleRoot(noBackupFilesDir: File): File = File(noBackupFilesDir, "tor-module")

    fun dataDir(noBackupFilesDir: File): File = File(noBackupFilesDir, "tor")

    fun moduleStore(noBackupFilesDir: File): TorModuleStore = TorModuleStore(moduleRoot(noBackupFilesDir), TorModulePins.table.moduleVersion)
}
