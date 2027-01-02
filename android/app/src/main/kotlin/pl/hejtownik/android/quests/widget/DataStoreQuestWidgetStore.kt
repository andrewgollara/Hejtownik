package pl.hejtownik.android.quests.widget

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

class DataStoreQuestWidgetStore(private val dataStore: DataStore<Preferences>) : QuestWidgetStore {

    override suspend fun snapshot(): QuestWidgetSnapshot? = try {
        dataStore.data.first().readSnapshot()
    } catch (e: IOException) {
        null
    }

    override suspend fun writeSnapshot(snapshot: QuestWidgetSnapshot) = edit { putSnapshot(snapshot) }

    override suspend fun markFailed() = edit { if (contains(Kind)) this[Failed] = true }

    override suspend fun counters(): QuestWidgetCounters = try {
        dataStore.data.first().readCounters()
    } catch (e: IOException) {
        QuestWidgetCounters()
    }

    override suspend fun writeCounters(counters: QuestWidgetCounters) = edit { putCounters(counters) }

    override suspend fun clearSnapshot() = edit { SnapshotKeys.forEach { remove(it) } }

    private suspend fun edit(block: MutablePreferences.() -> Unit) {
        try {
            dataStore.edit { it.block() }
        } catch (e: IOException) {
            return
        }
    }

    companion object {
        const val FILE_NAME = "hejtownik_quest_widget"

        private val Kind = stringPreferencesKey("kind")
        private val Account = stringPreferencesKey("account")
        private val Title = stringPreferencesKey("title")
        private val Progress = intPreferencesKey("progress")
        private val Threshold = intPreferencesKey("threshold")
        private val EndsAt = longPreferencesKey("ends_at")
        private val OfferAt = longPreferencesKey("offer_at")
        private val WrittenAt = longPreferencesKey("written_at")
        private val Failed = booleanPreferencesKey("failed")
        private val Day = stringPreferencesKey("day")
        private val Requests = intPreferencesKey("requests_today")
        private val NotBefore = longPreferencesKey("not_before")
        private val SnapshotKeys = listOf(Kind, Account, Title, Progress, Threshold, EndsAt, OfferAt, WrittenAt, Failed)
        private val PlainDay = Regex("^\\d{4}-\\d{2}-\\d{2}$")

        fun open(context: Context, scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)): DataStoreQuestWidgetStore {
            val appContext = context.applicationContext
            return DataStoreQuestWidgetStore(dataStoreOver(scope) { appContext.preferencesDataStoreFile(FILE_NAME) })
        }

        internal fun dataStoreOver(scope: CoroutineScope, file: () -> File): DataStore<Preferences> =
            PreferenceDataStoreFactory.create(corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }, scope = scope, produceFile = file)

        private fun instant(millis: Long?): Instant? = millis?.let { runCatching { Instant.fromEpochMilliseconds(it) }.getOrNull() }

        internal fun Preferences.readSnapshot(): QuestWidgetSnapshot? {
            val kind = this[Kind]?.let { name -> QuestWidgetKind.entries.firstOrNull { it.name == name } } ?: return null
            val account = this[Account]?.takeIf { it.isNotBlank() && it.length <= QuestWidgetSnapshot.MAX_ACCOUNT } ?: return null
            val writtenAt = instant(this[WrittenAt]) ?: return null
            return QuestWidgetSnapshot(
                kind = kind,
                account = account,
                title = QuestWidgetSnapshot.cleanTitle(this[Title].orEmpty()),
                progress = (this[Progress] ?: 0).coerceIn(0, 1_000_000),
                threshold = (this[Threshold] ?: 0).coerceIn(0, 1_000_000),
                endsAt = instant(this[EndsAt]),
                offerAt = instant(this[OfferAt]),
                writtenAt = writtenAt,
                failed = this[Failed] ?: false,
            )
        }

        internal fun MutablePreferences.putSnapshot(snapshot: QuestWidgetSnapshot) {
            this[Kind] = snapshot.kind.name
            this[Account] = snapshot.account
            this[Title] = QuestWidgetSnapshot.cleanTitle(snapshot.title)
            this[Progress] = snapshot.progress
            this[Threshold] = snapshot.threshold
            snapshot.endsAt?.let { this[EndsAt] = it.toEpochMilliseconds() } ?: remove(EndsAt)
            snapshot.offerAt?.let { this[OfferAt] = it.toEpochMilliseconds() } ?: remove(OfferAt)
            this[WrittenAt] = snapshot.writtenAt.toEpochMilliseconds()
            this[Failed] = snapshot.failed
        }

        internal fun Preferences.readCounters(): QuestWidgetCounters = QuestWidgetCounters(
            day = this[Day]?.takeIf { PlainDay.matches(it) },
            requestsToday = (this[Requests] ?: 0).coerceIn(0, 1_000),
            notBefore = instant(this[NotBefore]),
        )

        internal fun MutablePreferences.putCounters(counters: QuestWidgetCounters) {
            if (counters.day?.let(PlainDay::matches) == true) this[Day] = counters.day else remove(Day)
            this[Requests] = counters.requestsToday
            counters.notBefore?.let { this[NotBefore] = it.toEpochMilliseconds() } ?: remove(NotBefore)
        }
    }
}
