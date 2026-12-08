package pl.hejtownik.android.settings

import androidx.lifecycle.ViewModel

sealed interface VersionTap {

    data object Quiet : VersionTap

    data class Countdown(val remaining: Int) : VersionTap

    data object Unlocked : VersionTap

    data object AlreadyUnlocked : VersionTap
}

fun LocalSettings.withEliteLocked(): LocalSettings = copy(elite = elite.copy(unlocked = false))

class AboutViewModel(
    private val local: LocalSettingsStore,
    private val tapCounter: SecretTapCounter = SecretTapCounter(),
    private val nowMillis: () -> Long = { pl.hejtownik.android.clock.uptimeMillis() },
) : ViewModel() {

    fun onVersionTap(): VersionTap = when (val tap = tapCounter.tap(nowMillis())) {
        SecretTap.Quiet -> VersionTap.Quiet
        is SecretTap.Countdown -> VersionTap.Countdown(tap.remaining)
        SecretTap.Open -> if (local.settings.value.elite.unlocked) {
            VersionTap.AlreadyUnlocked
        } else {
            local.update { it.copy(elite = it.elite.copy(unlocked = true)) }
            VersionTap.Unlocked
        }
    }
}
