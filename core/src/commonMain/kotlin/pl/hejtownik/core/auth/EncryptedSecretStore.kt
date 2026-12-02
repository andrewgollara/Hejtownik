package pl.hejtownik.core.auth

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext
import kotlin.io.encoding.Base64

internal interface SecretCipher {
    fun encrypt(plain: ByteArray): ByteArray
    fun decrypt(data: ByteArray): ByteArray
}

internal interface KeyValueStorage {
    suspend fun get(key: String): String?
    suspend fun put(key: String, value: String)
    suspend fun remove(key: String)
}

internal class EncryptedSecretStore(
    private val cipher: SecretCipher,
    private val storage: KeyValueStorage,
    private val cipherContext: CoroutineContext = Dispatchers.Default,
) : SecretStore {

    override suspend fun read(key: String): String? {
        val stored = swallowingFailures<String?>(null) { storage.get(key) } ?: return null

        val value = swallowingFailures<String?>(null) { withContext(cipherContext) { open(key, stored) } }
        if (value == null) swallowingFailures(Unit) { storage.remove(key) }
        return value
    }

    override suspend fun write(key: String, value: String) {
        swallowingFailures(Unit) { storage.put(key, withContext(cipherContext) { seal(key, value) }) }
    }

    override suspend fun remove(key: String) {
        swallowingFailures(Unit) { storage.remove(key) }
    }

    private fun seal(key: String, value: String): String =
        Base64.encode(cipher.encrypt(slotPrefix(key) + value.encodeToByteArray()))

    private fun open(key: String, stored: String): String? {
        val plain = cipher.decrypt(Base64.decode(stored))
        val prefix = slotPrefix(key)
        if (plain.size < prefix.size || !prefix.indices.all { plain[it] == prefix[it] }) return null
        return plain.decodeToString(prefix.size, plain.size, throwOnInvalidSequence = true)
    }

    private fun slotPrefix(key: String): ByteArray = key.encodeToByteArray() + SLOT_SEPARATOR

    private companion object {
        const val SLOT_SEPARATOR: Byte = 0
    }
}
