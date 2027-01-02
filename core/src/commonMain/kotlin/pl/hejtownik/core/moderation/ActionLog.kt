package pl.hejtownik.core.moderation

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import pl.hejtownik.core.auth.SecretStore
import kotlin.random.Random
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant


enum class LoggedAction(val code: String) {
    Deleted("deleted"),
    TagsFixed("tags-fixed"),
    Flagged("flagged"),
    CommunityChanged("community-changed"),
    ModeratorNote("moderator-note"),
    Warning("warning"),
    Ban("ban"),
    ProfileCleared("profile-cleared"),
    AccountLocked("account-locked"),
    AccountObserved("account-observed"),
    Restored("restored"),
    Rejected("rejected"),
}

enum class LoggedTarget(val code: String) {
    Post("post"),
    Comment("comment"),
    User("user"),
}

enum class LoggedResult(val code: String) {
    Done("done"),
}

data class ActionLogEntry(
    val at: Instant,
    val action: LoggedAction,
    val target: LoggedTarget,
    val targetHash: String,
    val result: LoggedResult = LoggedResult.Done,
)

interface ActionLogSink {
    fun epoch(): Long

    suspend fun done(op: ModerationOp, stamp: Long = epoch())

    object None : ActionLogSink {
        override fun epoch(): Long = 0L
        override suspend fun done(op: ModerationOp, stamp: Long) = Unit
    }
}

internal class Touch(val action: LoggedAction, val target: LoggedTarget, val id: String)

private fun DecisionTarget.logged(): LoggedTarget = when (this) {
    DecisionTarget.Post -> LoggedTarget.Post
    DecisionTarget.Comment -> LoggedTarget.Comment
    DecisionTarget.User -> LoggedTarget.User
}

private fun ModerationAction.logged(): LoggedAction = when (this) {
    ModerationAction.Deleted -> LoggedAction.Deleted
    ModerationAction.TagsFixed -> LoggedAction.TagsFixed
    ModerationAction.Flagged -> LoggedAction.Flagged
    ModerationAction.CommunityChanged -> LoggedAction.CommunityChanged
    ModerationAction.ModeratorNote -> LoggedAction.ModeratorNote
    ModerationAction.Warning -> LoggedAction.Warning
    ModerationAction.Ban -> LoggedAction.Ban
    ModerationAction.ProfileCleared -> LoggedAction.ProfileCleared
    ModerationAction.AccountLocked -> LoggedAction.AccountLocked
    ModerationAction.AccountObserved -> LoggedAction.AccountObserved
}

internal fun ModerationOp.touches(): List<Touch> = when (this) {
    is ModerationOp.Decide -> {
        val target = decision.target.logged()
        buildList {
            if (decision.draft.type == DecisionType.Rejected) add(Touch(LoggedAction.Rejected, target, reportUuid))
            decision.draft.actions.forEach { add(Touch(it.logged(), target, reportUuid)) }
        }
    }
    is ModerationOp.Delete -> listOf(Touch(LoggedAction.Deleted, target.logged(), identifier))
    is ModerationOp.Restore -> listOf(Touch(LoggedAction.Restored, LoggedTarget.Post, slug))
    is ModerationOp.Flags -> buildList {
        if (nsfw != null) add(Touch(LoggedAction.Flagged, LoggedTarget.Post, slug))
        if (community != null) add(Touch(LoggedAction.CommunityChanged, LoggedTarget.Post, slug))
        if (moderatorNote != null) add(Touch(LoggedAction.ModeratorNote, LoggedTarget.Post, slug))
    }
    is ModerationOp.Warn -> listOf(Touch(LoggedAction.Warning, LoggedTarget.User, username))
}

class ActionLog(
    private val secrets: SecretStore,
    private val clock: Clock,
    private val ttl: Duration = DEFAULT_TTL,
    private val capacity: Int = DEFAULT_CAPACITY,
    private val newSalt: () -> String = ::randomSalt,
) : ActionLogSink {
    private val lock = Mutex()
    private var opened = false
    private var salt = ""
    private var items: List<ActionLogEntry> = emptyList()
    private val state = MutableStateFlow<List<ActionLogEntry>>(emptyList())
    private val generation = MutableStateFlow(0L)

    val entries: StateFlow<List<ActionLogEntry>> = state.asStateFlow()

    override fun epoch(): Long = generation.value

    override suspend fun done(op: ModerationOp, stamp: Long) {
        val touches = op.touches()
        if (touches.isEmpty()) return
        lock.withLock {
            if (stamp != generation.value) return
            open()
            val at = clock.now()
            val fresh = touches.map { ActionLogEntry(at, it.action, it.target, shortHash(salt, it.id)) }
            items = kept(fresh + items, at)
            save()
            state.value = items
        }
    }

    suspend fun refresh() {
        lock.withLock {
            open()
            val pruned = kept(items, clock.now())
            if (pruned.size != items.size) {
                items = pruned
                save()
            }
            state.value = items
        }
    }

    suspend fun clear() {
        generation.update { it + 1 }
        lock.withLock {
            opened = true
            salt = newSalt()
            items = emptyList()
            secrets.remove(KEY)
            state.value = emptyList()
        }
    }

    private suspend fun open() {
        if (opened) return
        val parsed = decode(secrets.read(KEY))
        salt = parsed.first.ifBlank { newSalt() }
        items = kept(parsed.second, clock.now())
        opened = true
    }

    private fun kept(all: List<ActionLogEntry>, now: Instant): List<ActionLogEntry> =
        all.filter { now - it.at <= ttl }.sortedByDescending { it.at }.take(capacity)

    private suspend fun save() {
        secrets.write(KEY, encode(salt, items))
    }

    companion object {
        const val KEY = "moderation.actionlog"
        val DEFAULT_TTL: Duration = 30.days
        const val DEFAULT_CAPACITY = 200
        private const val VERSION = "v1"

        internal fun encode(salt: String, entries: List<ActionLogEntry>): String = buildString {
            append(VERSION).append('\n').append(salt)
            for (e in entries) {
                append('\n').append(e.at.toEpochMilliseconds()).append('|').append(e.action.code).append('|').append(e.target.code).append('|')
                    .append(e.targetHash).append('|').append(e.result.code)
            }
        }

        internal fun decode(stored: String?): Pair<String, List<ActionLogEntry>> {
            val lines = stored?.lines().orEmpty()
            if (lines.firstOrNull() != VERSION) return "" to emptyList()
            val salt = lines.getOrNull(1).orEmpty().takeIf { s -> s.length in 8..64 && s.all { it.isLetterOrDigit() } }.orEmpty()
            val entries = lines.drop(2).mapNotNull { line ->
                val parts = line.split('|')
                if (parts.size != 5) return@mapNotNull null
                val millis = parts[0].toLongOrNull() ?: return@mapNotNull null
                val action = LoggedAction.entries.firstOrNull { it.code == parts[1] } ?: return@mapNotNull null
                val target = LoggedTarget.entries.firstOrNull { it.code == parts[2] } ?: return@mapNotNull null
                val hash = parts[3].takeIf { h -> h.length == HASH_LENGTH && h.all { it in '0'..'9' || it in 'a'..'f' } } ?: return@mapNotNull null
                val result = LoggedResult.entries.firstOrNull { it.code == parts[4] } ?: return@mapNotNull null
                ActionLogEntry(Instant.fromEpochMilliseconds(millis), action, target, hash, result)
            }
            return salt to entries
        }
    }
}

private const val HASH_LENGTH = 8

internal fun shortHash(salt: String, id: String): String {
    var h = 0xcbf29ce484222325uL
    for (b in "$salt:${id.trim().lowercase()}".encodeToByteArray()) h = (h xor b.toUByte().toULong()) * 0x100000001b3uL
    h = h xor (h shr 33)
    h *= 0xff51afd7ed558ccduL
    h = h xor (h shr 33)
    return h.toString(16).padStart(16, '0').take(HASH_LENGTH)
}

private fun randomSalt(): String = Random.nextBytes(12).joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
