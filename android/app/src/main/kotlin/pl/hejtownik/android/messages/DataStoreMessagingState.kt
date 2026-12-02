package pl.hejtownik.android.messages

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
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import pl.hejtownik.core.model.MessagingAccess
import java.io.File
import kotlin.time.Instant

class DataStoreMessagingState private constructor(
    private val dataStore: DataStore<Preferences>,
    scope: CoroutineScope,
    initial: MessagingState,
) : MessagingStateStore {

    private val flow = MutableStateFlow(initial)
    override val state: StateFlow<MessagingState> = flow.asStateFlow()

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

    override fun update(transform: (MessagingState) -> MessagingState) {
        flow.updateAndGet(transform)
        unsaved.trySend(Unit)
    }

    override suspend fun commit(transform: (MessagingState) -> MessagingState) {
        flow.updateAndGet(transform)
        save()
    }

    companion object {
        private val Account = stringPreferencesKey("account")
        private val Access = stringPreferencesKey("access")
        private val CardDismissed = booleanPreferencesKey("card_dismissed")
        private val BubbleOffered = booleanPreferencesKey("bubble_offered")
        private val Baselined = booleanPreferencesKey("baselined")
        private val NotBefore = longPreferencesKey("not_before")
        private val UnreadConversations = intPreferencesKey("unread_conversations")
        private val UnreadNotifications = intPreferencesKey("unread_notifications")
        private val Announced = stringPreferencesKey("announced")
        private val RepliesWatermark = longPreferencesKey("replies_watermark")

        fun open(context: Context, scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)): DataStoreMessagingState {
            val appContext = context.applicationContext
            return open(messagesStateDataStore(scope) { appContext.preferencesDataStoreFile("hejtownik_messages_state") }, scope)
        }

        fun open(dataStore: DataStore<Preferences>, scope: CoroutineScope): DataStoreMessagingState {
            val initial = try {
                runBlocking { dataStore.data.first().read() }
            } catch (e: IOException) {
                MessagingState()
            }
            return DataStoreMessagingState(dataStore, scope, initial)
        }

        internal fun messagesStateDataStore(scope: CoroutineScope, file: () -> File): DataStore<Preferences> =
            PreferenceDataStoreFactory.create(corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }, scope = scope, produceFile = file)

        private val PlainId = Regex("^[A-Za-z0-9-]{1,64}$")

        internal fun Preferences.read(): MessagingState = MessagingState(
            account = this[Account]?.takeIf { it.isNotBlank() && it.length <= 64 },
            access = decodeAccess(this[Access]),
            cardDismissed = this[CardDismissed] ?: false,
            bubbleOffered = this[BubbleOffered] ?: false,
            baselined = this[Baselined] ?: false,
            notBefore = this[NotBefore]?.let(::instantOrNull),
            unreadConversations = (this[UnreadConversations] ?: 0).coerceAtLeast(0),
            unreadNotifications = (this[UnreadNotifications] ?: 0).coerceAtLeast(0),
            announced = decodeAnnounced(this[Announced]),
            repliesWatermark = this[RepliesWatermark]?.let(::instantOrNull),
        )

        internal fun MutablePreferences.write(state: MessagingState) {
            if (state.account == null) remove(Account) else this[Account] = state.account
            this[Access] = encodeAccess(state.access)
            this[CardDismissed] = state.cardDismissed
            this[BubbleOffered] = state.bubbleOffered
            this[Baselined] = state.baselined
            state.notBefore?.let { this[NotBefore] = it.toEpochMilliseconds() } ?: remove(NotBefore)
            this[UnreadConversations] = state.unreadConversations
            this[UnreadNotifications] = state.unreadNotifications
            this[Announced] = encodeAnnounced(state.announced)
            state.repliesWatermark?.let { this[RepliesWatermark] = it.toEpochMilliseconds() } ?: remove(RepliesWatermark)
        }

        private fun instantOrNull(millis: Long): Instant? = runCatching { Instant.fromEpochMilliseconds(millis) }.getOrNull()

        internal fun encodeAccess(access: MessagingAccess): String = when (access) {
            MessagingAccess.Unknown -> "unknown"
            MessagingAccess.Verified -> "verified"
            is MessagingAccess.NoAccess -> "noaccess:" + (access.at?.toEpochMilliseconds() ?: "")
        }

        internal fun decodeAccess(raw: String?): MessagingAccess = when {
            raw == "verified" -> MessagingAccess.Verified
            raw != null && raw.startsWith("noaccess:") -> MessagingAccess.NoAccess(raw.substringAfter(':').toLongOrNull()?.let(::instantOrNull))
            else -> MessagingAccess.Unknown
        }

        internal fun encodeAnnounced(announced: Map<String, String>): String =
            announced.entries.filter { PlainId.matches(it.key) && PlainId.matches(it.value) }.joinToString(",") { "${it.key}:${it.value}" }

        internal fun decodeAnnounced(raw: String?): Map<String, String> {
            if (raw.isNullOrEmpty()) return emptyMap()
            val out = LinkedHashMap<String, String>()
            for (pair in raw.split(',').take(MessagingState.MAX_ANNOUNCED * 2)) {
                val conversation = pair.substringBefore(':', "")
                val message = pair.substringAfter(':', "")
                if (PlainId.matches(conversation) && PlainId.matches(message)) out[conversation] = message
            }
            while (out.size > MessagingState.MAX_ANNOUNCED) out.remove(out.keys.first())
            return out
        }
    }
}
