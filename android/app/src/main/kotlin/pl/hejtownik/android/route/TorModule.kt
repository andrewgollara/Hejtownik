package pl.hejtownik.android.route

import java.util.Locale

enum class TorInstallFailure {
    NotPublished,

    AddressRefused,

    BadSize,

    BadDigest,

    NetworkFailed,
}

sealed interface TorInstallOutcome {
    data object Installed : TorInstallOutcome

    data object Cancelled : TorInstallOutcome

    data object UnsupportedPhone : TorInstallOutcome

    data object Busy : TorInstallOutcome

    data class Failed(val why: TorInstallFailure) : TorInstallOutcome
}

interface TorModuleInstaller {
    fun install(progress: (read: Long, total: Long) -> Unit): TorInstallOutcome

    fun cancel()
}

enum class TorModuleOnDisk {
    UnsupportedPhone,

    Absent,

    Present,

    Outdated,

    Damaged,
}

interface TorModuleInventory {
    val pinnedSize: Long?

    fun inspect(): TorModuleOnDisk

    fun removeAll(): Boolean
}

sealed interface TorModuleState {
    data object Hidden : TorModuleState

    data object Checking : TorModuleState

    data object UnsupportedPhone : TorModuleState

    data class NotInstalled(val sizeBytes: Long) : TorModuleState

    data class Outdated(val sizeBytes: Long) : TorModuleState

    data class Damaged(val sizeBytes: Long) : TorModuleState

    data class Installed(val sizeBytes: Long) : TorModuleState

    data class Downloading(val read: Long, val total: Long) : TorModuleState

    data class Failed(val why: TorInstallFailure, val sizeBytes: Long) : TorModuleState
}

val TorModuleState.blocksTor: Boolean get() = this !is TorModuleState.Hidden && this !is TorModuleState.Installed

fun formatMegabytes(bytes: Long): String = String.format(Locale.forLanguageTag("pl-PL"), "%.1f MB", bytes / (1024.0 * 1024.0))
