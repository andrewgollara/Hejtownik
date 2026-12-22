package pl.hejtownik.android.quests.reminder

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.IOException
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import java.io.File
import kotlin.time.Instant

class DataStoreQuestReminderStore(private val dataStore: DataStore<Preferences>) : QuestReminderStore {

    override suspend fun load(): QuestReminderState = try {
        dataStore.data.first().read()
    } catch (e: IOException) {
        QuestReminderState()
    }

    override suspend fun save(state: QuestReminderState) {
        try {
            dataStore.edit { it.write(state) }
        } catch (e: IOException) {

        }
    }

    override suspend fun clear() {
        try {
            dataStore.edit { it.clear() }
        } catch (e: IOException) {

        }
    }

    companion object {
        private val Account = stringPreferencesKey("account")
        private val Baselined = booleanPreferencesKey("baselined")
        private val OfferFor = stringPreferencesKey("offer_for")
        private val EndingFor = stringPreferencesKey("ending_for")
        private val Day = stringPreferencesKey("day")
        private val Requests = intPreferencesKey("requests_today")
        private val NotBefore = longPreferencesKey("not_before")
        private val PlainId = Regex("^[A-Za-z0-9-]{1,64}$")
        private val PlainDay = Regex("^\\d{4}-\\d{2}-\\d{2}$")

        fun open(context: Context, scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)): DataStoreQuestReminderStore {
            val appContext = context.applicationContext
            return DataStoreQuestReminderStore(dataStoreOver(scope) { appContext.preferencesDataStoreFile(FILE_NAME) })
        }

        const val FILE_NAME = "hejtownik_quest_reminders"

        internal fun dataStoreOver(scope: CoroutineScope, file: () -> File): DataStore<Preferences> =
            PreferenceDataStoreFactory.create(corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }, scope = scope, produceFile = file)

        internal fun Preferences.read(): QuestReminderState = QuestReminderState(
            account = this[Account]?.takeIf { it.isNotBlank() && it.length <= 64 },
            baselined = this[Baselined] ?: false,
            offerNotifiedFor = this[OfferFor]?.takeIf { PlainId.matches(it) },
            endingNotifiedFor = this[EndingFor]?.takeIf { PlainId.matches(it) },
            day = this[Day]?.takeIf { PlainDay.matches(it) },
            requestsToday = (this[Requests] ?: 0).coerceIn(0, 1_000),
            notBefore = this[NotBefore]?.let { millis -> runCatching { Instant.fromEpochMilliseconds(millis) }.getOrNull() },
        )

        internal fun MutablePreferences.write(state: QuestReminderState) {
            if (state.account == null) remove(Account) else this[Account] = state.account
            this[Baselined] = state.baselined
            if (state.offerNotifiedFor?.let(PlainId::matches) == true) this[OfferFor] = state.offerNotifiedFor else remove(OfferFor)
            if (state.endingNotifiedFor?.let(PlainId::matches) == true) this[EndingFor] = state.endingNotifiedFor else remove(EndingFor)
            if (state.day?.let(PlainDay::matches) == true) this[Day] = state.day else remove(Day)
            this[Requests] = state.requestsToday
            state.notBefore?.let { this[NotBefore] = it.toEpochMilliseconds() } ?: remove(NotBefore)
        }
    }
}
