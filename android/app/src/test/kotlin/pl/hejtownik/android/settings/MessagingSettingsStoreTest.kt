package pl.hejtownik.android.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import androidx.datastore.preferences.core.booleanPreferencesKey
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MessagingSettingsStoreTest {

    private val scopes = mutableListOf<CoroutineScope>()

    @AfterTest
    fun cleanUp() = scopes.forEach { it.cancel() }

    private class InMemoryPreferences : DataStore<Preferences> {
        private val state = MutableStateFlow(emptyPreferences())
        override val data: Flow<Preferences> = state
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            val next = transform(state.value)
            state.value = next
            return next
        }
    }

    private fun open(disk: DataStore<Preferences>): DataStoreLocalSettings {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO).also { scopes += it }
        return DataStoreLocalSettings.open(disk, scope)
    }

    @Test
    fun everyDefaultIsThePrivateAndQuietOne() {
        val messaging = LocalSettings().messaging
        assertFalse(messaging.messagingEnabledByUser, "message notifications are off until the person says yes (16.4)")
        assertFalse(messaging.repliesEnabled, "replies are opt-in too")
        assertFalse(messaging.onlyFromFollowed)
        assertFalse(messaging.quietHours.enabled)
        assertEquals(22 * 60, messaging.quietHours.fromMinute, "when switched on: 22:00")
        assertEquals(7 * 60, messaging.quietHours.toMinute, "to 07:00")
        assertEquals(PollInterval.Quarter, messaging.pollInterval, "15 minutes")
        assertEquals(MessageTextMode.HiddenOnLockScreen, messaging.textMode, "no text on a locked screen")
        assertFalse(messaging.bubblesEnabled, "bubbles are off until the one-time offer is accepted")
        assertFalse(messaging.anyKindOn, "nothing is scheduled by default")
    }

    @Test
    fun anyKindIsOnWhenEitherSwitchIs() {
        assertTrue(MessagingSettings(messagingEnabledByUser = true).anyKindOn)
        assertTrue(MessagingSettings(repliesEnabled = true).anyKindOn)
    }

    @Test
    fun theWordsOnDiskAreFixedAndUnknownOnesAreTheDefaults() {
        assertEquals(listOf("hidden", "always", "never"), MessageTextMode.entries.map { it.stored }, "these words are on disk")
        assertEquals(listOf("15", "30", "60", "120"), PollInterval.entries.map { it.stored })
        assertEquals(listOf(15, 30, 60, 120), PollInterval.entries.map { it.minutes })
        for (bad in listOf(null, "", "ALWAYS", " never", "3")) {
            assertEquals(MessageTextMode.HiddenOnLockScreen, MessageTextMode.fromStored(bad), "'$bad'")
            assertEquals(PollInterval.Quarter, PollInterval.fromStored(bad), "'$bad'")
        }
        assertEquals(480, QuietHoursSetting.minuteOrDefault(480, 0))
        for (bad in listOf(null, -1, 1440, 99_999)) assertEquals(7, QuietHoursSetting.minuteOrDefault(bad, 7), "$bad")
    }

    @Test
    fun theMessagingSettingsAreThereAgainAtTheNextStart() = runBlocking {
        val disk = InMemoryPreferences()
        val chosen = MessagingSettings(
            messagingEnabledByUser = true,
            repliesEnabled = true,
            onlyFromFollowed = true,
            quietHours = QuietHoursSetting(enabled = true, fromMinute = 23 * 60 + 30, toMinute = 6 * 60 + 15),
            pollInterval = PollInterval.Hour,
            textMode = MessageTextMode.Never,
            bubblesEnabled = true,
        )
        val first = open(disk)
        first.update { it.copy(messaging = chosen) }
        assertEquals(chosen, first.settings.value.messaging, "in memory at once")
        withTimeout(5_000) { disk.data.first { it[stringPreferencesKey("msg_text_mode")] == "never" && it[booleanPreferencesKey("msg_enabled")] == true } }

        assertEquals(chosen, open(disk).settings.value.messaging)
    }

    @Test
    fun theMessagingKeysAreNamedMsgAndDoNotTouchTheOtherSettings() = runBlocking {
        val disk = InMemoryPreferences()
        val store = open(disk)
        store.update { it.copy(messaging = MessagingSettings(messagingEnabledByUser = true)) }
        withTimeout(5_000) { disk.data.first { it[booleanPreferencesKey("msg_enabled")] == true } }
        val keys = disk.data.first().asMap().keys.map { it.name }
        assertTrue(keys.filter { it.startsWith("msg_") }.size >= 6, "the group's keys: $keys")
        assertEquals(ThemeChoice.System, open(disk).settings.value.theme, "the theme is as it was")
    }

    @Test
    fun damagedMessagingValuesReadAsTheDefaults() = runBlocking {
        val disk = InMemoryPreferences()
        disk.edit {
            it[stringPreferencesKey("msg_text_mode")] = "Everything"
            it[stringPreferencesKey("msg_interval")] = "1"
            it[intPreferencesKey("msg_quiet_from")] = 99_999
            it[intPreferencesKey("msg_quiet_to")] = -5
        }
        assertEquals(MessagingSettings(), open(disk).settings.value.messaging)
    }
}
