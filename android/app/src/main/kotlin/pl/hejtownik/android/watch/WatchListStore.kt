package pl.hejtownik.android.watch

import pl.hejtownik.core.auth.SecretStore
import pl.hejtownik.core.watch.WatchList
import pl.hejtownik.core.watch.WatchListCodec
import pl.hejtownik.core.watch.WatchListLoad
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

sealed interface WatchStored {
    data object Missing : WatchStored

    data object Unreadable : WatchStored

    class Loaded(val list: WatchList, val skipped: Int) : WatchStored {
        override fun toString(): String = "Loaded(redacted)"
    }
}

interface WatchListStore {
    suspend fun load(account: String): WatchStored

    suspend fun save(account: String, list: WatchList): Boolean

    suspend fun clear(account: String)

    suspend fun clearAll()
}

class SecretWatchListStore(
    private val secrets: SecretStore,
    private val newSalt: () -> ByteArray = { randomSalt() },
) : WatchListStore {

    private val lock = Mutex()
    private var salt: ByteArray? = null

    override suspend fun load(account: String): WatchStored {
        val key = keyOf(account)
        val own = key?.let { secrets.read(it) }
        if (own != null) addToIndex(key)
        val stored = own ?: moveOldValue(account, key) ?: return WatchStored.Missing
        return when (val decoded = WatchListCodec.decode(stored)) {
            is WatchListLoad.Loaded -> WatchStored.Loaded(decoded.list, decoded.skipped)
            is WatchListLoad.Unreadable -> WatchStored.Unreadable
        }
    }

    override suspend fun save(account: String, list: WatchList): Boolean {
        val key = keyOf(account) ?: return false
        if (!addToIndex(key)) return false
        val text = WatchListCodec.encode(list)
        secrets.write(key, text)
        val kept = secrets.read(key) == text
        if (kept) secrets.remove(legacyKeyOf(account))
        return kept
    }

    override suspend fun clear(account: String) {
        keyOf(account)?.let {
            secrets.remove(it)
            removeFromIndex(it)
        }
        secrets.remove(legacyKeyOf(account))
    }

    override suspend fun clearAll() = lock.withLock { dropIndexed() }

    private suspend fun moveOldValue(account: String, key: String?): String? {
        val old = legacyKeyOf(account)
        val value = secrets.read(old) ?: return null
        if (key != null && addToIndex(key)) {
            secrets.write(key, value)
            if (secrets.read(key) == value) secrets.remove(old)
        }
        return value
    }

    private suspend fun keyOf(account: String): String? {
        val mac = Mac.getInstance(HMAC)
        mac.init(SecretKeySpec(saltOfThisInstall() ?: return null, HMAC))
        return KEY_PREFIX + shortHex(mac.doFinal(normalized(account)))
    }

    private suspend fun saltOfThisInstall(): ByteArray? = lock.withLock {
        salt?.let { return@withLock it }
        val primary = secrets.read(SALT_KEY)?.let { bytesOf(it) }
        val backup = secrets.read(SALT_BACKUP_KEY)?.let { bytesOf(it) }
        val found = primary ?: backup
        if (found != null) {
            if (primary == null) secrets.write(SALT_KEY, found.toHex())
            if (backup == null) secrets.write(SALT_BACKUP_KEY, found.toHex())
            salt = found
            return@withLock found
        }
        val fresh = newSalt()
        dropIndexed()
        secrets.write(SALT_KEY, fresh.toHex())
        secrets.write(SALT_BACKUP_KEY, fresh.toHex())
        if (secrets.read(SALT_KEY) != fresh.toHex()) return@withLock null
        salt = fresh
        fresh
    }

    private suspend fun indexed(): List<String> = secrets.read(INDEX_KEY)?.split(',')?.filter { it.startsWith(KEY_PREFIX) }.orEmpty()

    private suspend fun writeIndex(keys: List<String>) {
        if (keys.isEmpty()) secrets.remove(INDEX_KEY) else secrets.write(INDEX_KEY, keys.joinToString(","))
    }

    private suspend fun addToIndex(key: String): Boolean = lock.withLock {
        val keys = indexed()
        if (key in keys) return@withLock true
        writeIndex(keys + key)
        key in indexed()
    }

    private suspend fun removeFromIndex(key: String) = lock.withLock { writeIndex(indexed() - key) }

    private suspend fun dropIndexed() {
        for (key in indexed()) secrets.remove(key)
        secrets.remove(INDEX_KEY)
    }

    companion object {
        const val KEY_PREFIX = "watch.list."
        const val SALT_KEY = "watch.salt"
        const val SALT_BACKUP_KEY = "watch.salt.b"
        const val INDEX_KEY = "watch.index"
        private const val HMAC = "HmacSHA256"
        private const val SHORT_HASH_BYTES = 8
        private const val SALT_BYTES = 16

        internal fun legacyKeyOf(account: String): String = KEY_PREFIX + shortHex(MessageDigest.getInstance("SHA-256").digest(normalized(account)))

        private fun normalized(account: String): ByteArray = account.trim().lowercase(Locale.ROOT).encodeToByteArray()

        private fun shortHex(digest: ByteArray): String = digest.take(SHORT_HASH_BYTES).joinToString("") { "%02x".format(it) }

        private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

        private fun bytesOf(hex: String): ByteArray? =
            if (hex.length == SALT_BYTES * 2 && hex.all { it in '0'..'9' || it in 'a'..'f' }) ByteArray(SALT_BYTES) { hex.substring(it * 2, it * 2 + 2).toInt(16).toByte() } else null

        private fun randomSalt(): ByteArray = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }
    }
}
