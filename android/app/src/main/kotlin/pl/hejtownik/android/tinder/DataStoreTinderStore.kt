package pl.hejtownik.android.tinder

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
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import pl.hejtownik.android.nav.cleanUsernameOrNull
import pl.hejtownik.core.link.isHejtoHttpsUrl
import pl.hejtownik.core.words.DisplayText
import java.io.File

class DataStoreTinderStore private constructor(
    private val dataStore: DataStore<Preferences>,
    scope: CoroutineScope,
    initial: TinderState,
) : TinderStore {

    private val flow = MutableStateFlow(initial)
    override val state: StateFlow<TinderState> = flow.asStateFlow()

    private val unsaved = Channel<Unit>(Channel.CONFLATED)

    init {
        scope.launch {
            for (ignored in unsaved) save()
        }
    }

    private suspend fun save() {
        try {
            dataStore.edit { it.write(flow.value) }
        } catch (e: IOException) {

        }
    }

    override fun update(transform: (TinderState) -> TinderState) {
        flow.update(transform)
        unsaved.trySend(Unit)
    }

    override suspend fun commit(transform: (TinderState) -> TinderState) {
        flow.update(transform)
        save()
    }

    override suspend fun clear() = withContext(NonCancellable) { commit { TinderState() } }

    companion object {
        private const val SCHEMA = 2
        private val Schema = intPreferencesKey("v")
        private val Account = stringPreferencesKey("account")
        private val Enabled = booleanPreferencesKey("enabled")
        private val Consent = intPreferencesKey("consent")
        private val Swipes = stringPreferencesKey("swipes")
        private val Matches = stringPreferencesKey("matches")
        private val Excluded = stringPreferencesKey("excluded")

        fun open(context: Context, scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)): DataStoreTinderStore {
            val appContext = context.applicationContext
            return open(tinderDataStore(scope) { appContext.preferencesDataStoreFile(FILE) }, scope)
        }

        fun open(
            dataStore: DataStore<Preferences>,
            scope: CoroutineScope,
            now: () -> Long = { System.currentTimeMillis() },
        ): DataStoreTinderStore {
            val initial = try {
                runBlocking {
                    val prefs = dataStore.data.first()
                    val state = prefs.read().withoutExpiredMatches(now())
                    if (prefs.asMap().isNotEmpty() && prefs[Schema] != SCHEMA) {

                        dataStore.edit { it.write(TinderState()) }
                    }
                    state
                }
            } catch (e: IOException) {
                TinderState()
            }
            return DataStoreTinderStore(dataStore, scope, initial)
        }

        internal const val FILE = "hejtownik_tinder"

        internal fun tinderDataStore(scope: CoroutineScope, file: () -> File): DataStore<Preferences> =
            PreferenceDataStoreFactory.create(corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }, scope = scope, produceFile = file)

        internal fun Preferences.read(): TinderState {
            if (this[Schema] != SCHEMA) return TinderState()
            val swipes = this[Swipes].orEmpty().lineSequence().mapNotNull(::decodeSwipe).fold(TinderState()) { state, swipe -> state.withSwipe(swipe.username, swipe.decision) }.swipes
            val matches = this[Matches].orEmpty().lineSequence().mapNotNull(::decodeMatch).fold(TinderState()) { state, record -> state.withMatch(record) }.matches
            val excluded = this[Excluded].orEmpty().lineSequence().filter { it.length in 3..MAX_WORD && it.all { c -> c.isLetterOrDigit() } }.distinct().take(TinderState.MAX_EXCLUDED).toList()
            return TinderState(
                account = this[Account]?.takeIf { it.isNotBlank() && it.length <= MAX_ACCOUNT },
                enabled = this[Enabled] ?: false,
                consentVersion = (this[Consent] ?: 0).coerceAtLeast(0),
                swipes = swipes,
                matches = matches,
                excludedWords = excluded,
            )
        }

        internal fun MutablePreferences.write(state: TinderState) {
            clear()
            if (state == TinderState()) return
            this[Schema] = SCHEMA
            if (state.account != null) this[Account] = state.account
            if (state.enabled) this[Enabled] = true
            if (state.consentVersion > 0) this[Consent] = state.consentVersion
            if (state.swipes.isNotEmpty()) this[Swipes] = state.swipes.joinToString("\n") { "${if (it.decision == SwipeDecision.Match) 'm' else 'p'} ${it.username}" }
            if (state.matches.isNotEmpty()) this[Matches] = state.matches.joinToString("\n", transform = ::encodeMatch)
            if (state.excludedWords.isNotEmpty()) this[Excluded] = state.excludedWords.joinToString("\n")
        }

        private fun decodeSwipe(line: String): Swipe? {
            if (line.length < 3 || line[1] != ' ') return null
            val decision = when (line[0]) {
                'm' -> SwipeDecision.Match
                'p' -> SwipeDecision.Pass
                else -> return null
            }
            val name = cleanUsernameOrNull(line.substring(2))?.takeIf { it == line.substring(2) } ?: return null
            return Swipe(name, decision)
        }

        private fun encodeMatch(m: MatchRecord): String =
            listOf(m.username, m.avatarUrl.orEmpty(), DisplayText.sanitize(m.rank, DisplayText.RANK_MAX), m.chips.joinToString(","), m.matchedAtMillis.toString()).joinToString("\t")

        private fun decodeMatch(line: String): MatchRecord? {
            val parts = line.split('\t')
            if (parts.size != 5) return null
            val name = cleanUsernameOrNull(parts[0])?.takeIf { it == parts[0] } ?: return null
            val avatar = parts[1].takeIf { it.isNotEmpty() && isHejtoHttpsUrl(it) }
            val rank = DisplayText.sanitize(parts[2], DisplayText.RANK_MAX).takeIf { it.isNotEmpty() }
            val chips = parts[3].split(',').map { DisplayText.sanitize(it, DisplayText.CHIP_MAX) }.filter { it.isNotEmpty() }.take(MAX_CHIPS)
            val at = parts[4].toLongOrNull()?.takeIf { it >= 0 } ?: return null
            return MatchRecord(name, avatar, rank, chips, at)
        }

        private const val MAX_ACCOUNT = 64
        private const val MAX_WORD = 30
        private const val MAX_CHIPS = 5
    }
}
