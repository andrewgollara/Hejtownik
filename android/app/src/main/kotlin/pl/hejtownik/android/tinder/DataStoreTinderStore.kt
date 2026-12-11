package pl.hejtownik.android.tinder

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.IOException
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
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

    suspend fun commit(transform: (TinderState) -> TinderState) {
        flow.update(transform)
        save()
    }

    override suspend fun clear() = withContext(NonCancellable) { commit { TinderState() } }

    companion object {
        private val Account = stringPreferencesKey("account")
        private val Swipes = stringPreferencesKey("swipes")

        fun open(context: Context, scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)): DataStoreTinderStore {
            val appContext = context.applicationContext
            return open(tinderDataStore(scope) { appContext.preferencesDataStoreFile("hejtownik_tinder") }, scope)
        }

        fun open(dataStore: DataStore<Preferences>, scope: CoroutineScope): DataStoreTinderStore {
            val initial = try {
                runBlocking { dataStore.data.first().read() }
            } catch (e: IOException) {
                TinderState()
            }
            return DataStoreTinderStore(dataStore, scope, initial)
        }

        internal fun tinderDataStore(scope: CoroutineScope, file: () -> File): DataStore<Preferences> =
            PreferenceDataStoreFactory.create(corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }, scope = scope, produceFile = file)

        internal fun Preferences.read(): TinderState {
            val swipes = this[Swipes].orEmpty().lineSequence().mapNotNull(::decodeSwipe).fold(TinderState()) { state, swipe -> state.withSwipe(swipe.username, swipe.decision) }.swipes
            return TinderState(account = this[Account]?.takeIf { it.isNotBlank() && it.length <= MAX_ACCOUNT }, swipes = swipes)
        }

        internal fun MutablePreferences.write(state: TinderState) {
            clear()
            if (state.account != null) this[Account] = state.account
            if (state.swipes.isNotEmpty()) this[Swipes] = state.swipes.joinToString("\n") { "${if (it.decision == SwipeDecision.Match) 'm' else 'p'} ${it.username}" }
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

        private const val MAX_ACCOUNT = 64
    }
}
