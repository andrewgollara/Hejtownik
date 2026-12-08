package pl.hejtownik.android.settings

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AboutViewModelTest {

    private val store = InMemoryLocalSettings()
    private var now = 1_000L
    private val vm = AboutViewModel(local = store, nowMillis = { now })

    private fun tap(): VersionTap {
        now += 300
        return vm.onVersionTap()
    }

    @Test
    fun sevenQuickTapsUnlockAndTheCountdownStartsAtTheThirdTap() {
        val results = List(7) { tap() }
        assertEquals(
            listOf(
                VersionTap.Quiet, VersionTap.Quiet, VersionTap.Countdown(4), VersionTap.Countdown(3),
                VersionTap.Countdown(2), VersionTap.Countdown(1), VersionTap.Unlocked,
            ),
            results,
        )
        assertTrue(store.settings.value.elite.unlocked)
    }

    @Test
    fun theOptionsAreLockedUntilTheSeventhTap() {
        repeat(6) { tap() }
        assertFalse(store.settings.value.elite.unlocked)
    }

    @Test
    fun aPauseStartsTheCountOver() {
        repeat(5) { tap() }
        now += SecretTapCounter().maxGapMillis + 1
        assertEquals(VersionTap.Quiet, vm.onVersionTap())
        repeat(5) { tap() }
        assertFalse(store.settings.value.elite.unlocked, "five and one after the pause is not seven")
    }

    @Test
    fun tappingAgainWhenAlreadyUnlockedOnlySaysSoAndKeepsTheTexts() {
        store.update { it.copy(elite = EliteSettings(unlocked = true, memorialTexts = listOf("a"))) }
        val results = List(7) { tap() }
        assertEquals(VersionTap.AlreadyUnlocked, results.last())
        assertEquals(EliteSettings(unlocked = true, memorialTexts = listOf("a")), store.settings.value.elite)
    }

    @Test
    fun relockingHidesTheOptionsAgainAndKeepsTheTextsAndCanBeUnlockedAgain() {
        store.update { it.copy(elite = EliteSettings(unlocked = true, memorialTexts = listOf("a"))) }
        store.update { it.withEliteLocked() }
        assertEquals(EliteSettings(unlocked = false, memorialTexts = listOf("a")), store.settings.value.elite)
        repeat(7) { tap() }
        assertTrue(store.settings.value.elite.unlocked)
    }
}
