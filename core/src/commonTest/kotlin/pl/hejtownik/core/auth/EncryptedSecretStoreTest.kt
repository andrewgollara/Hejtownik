package pl.hejtownik.core.auth

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.test.runTest
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.cancellation.CancellationException
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal class XorCipher(private val key: Byte = 0x5A) : SecretCipher {
    override fun encrypt(plain: ByteArray): ByteArray = ByteArray(plain.size) { (plain[it].toInt() xor key.toInt()).toByte() }
    override fun decrypt(data: ByteArray): ByteArray = encrypt(data)
}

internal class TaggedXorCipher(private val key: Byte) : SecretCipher {
    override fun encrypt(plain: ByteArray): ByteArray = xor(plain) + tag(plain)

    override fun decrypt(data: ByteArray): ByteArray {
        check(data.isNotEmpty()) { "too short" }
        val plain = xor(data.copyOfRange(0, data.size - 1))
        check(tag(plain) == data.last()) { "bad tag" }
        return plain
    }

    private fun xor(bytes: ByteArray) = ByteArray(bytes.size) { (bytes[it].toInt() xor key.toInt()).toByte() }
    private fun tag(plain: ByteArray): Byte = plain.fold(key.toInt() and 0xFF) { acc, b -> (acc * 31 + b) and 0xFF }.toByte()
}

internal class ThrowingCipher(private val message: String) : SecretCipher {
    override fun encrypt(plain: ByteArray): ByteArray = throw IllegalStateException(message)
    override fun decrypt(data: ByteArray): ByteArray = throw IllegalStateException(message)
}

internal open class InMemoryStorage : KeyValueStorage {
    val map = mutableMapOf<String, String>()
    override suspend fun get(key: String): String? = map[key]
    override suspend fun put(key: String, value: String) { map[key] = value }
    override suspend fun remove(key: String) { map.remove(key) }
}

internal const val FAKE_SECRET_IN_MESSAGE = "FAKE-SECRET-IN-EXCEPTION-MESSAGE"

internal class BrokenStorage(private val failure: () -> Throwable) : InMemoryStorage() {
    override suspend fun get(key: String): String? = throw failure()
    override suspend fun put(key: String, value: String) = throw failure()
    override suspend fun remove(key: String) = throw failure()
}

class EncryptedSecretStoreTest {

    private val storage = InMemoryStorage()
    private val store = EncryptedSecretStore(XorCipher(), storage)

    @Test
    fun roundTripsUnicodeValues() = runTest {
        store.write("password", "zażółć gęślą jaźń p%6m*V!\"a@U H")
        assertEquals("zażółć gęślą jaźń p%6m*V!\"a@U H", store.read("password"))
    }

    @Test
    fun emptyValueRoundTrips() = runTest {
        store.write("k", "")
        assertEquals("", store.read("k"))
    }

    @Test
    fun storageNeverSeesPlaintext() = runTest {
        store.write("token", "PLAINTEXT-SECRET")
        val stored = storage.map.getValue("token")
        assertNotEquals("PLAINTEXT-SECRET", stored)
        assertFalse("PLAINTEXT-SECRET" in stored)
        Base64.decode(stored)
    }

    @Test
    fun missingKeyReadsAsNull() = runTest {
        assertNull(store.read("nothing"))
    }

    @Test
    fun removeForgetsTheValue() = runTest {
        store.write("k", "v")
        store.remove("k")
        assertNull(store.read("k"))
        assertNull(storage.map["k"])
    }

    @Test
    fun corruptCiphertextReadsAsNullInsteadOfThrowing() = runTest {
        storage.map["k"] = "not base64 at all!!!"
        assertNull(store.read("k"))
    }

    @Test
    fun corruptCiphertextIsDeletedSoItIsNotRetriedForever() = runTest {
        storage.map["k"] = "not base64 at all!!!"
        assertNull(store.read("k"))
        assertNull(storage.map["k"])
    }

    @Test
    fun inMemorySecretStoreBehavesLikeAMap() = runTest {
        val memory = InMemorySecretStore()
        assertNull(memory.read("a"))
        memory.write("a", "1")
        assertEquals("1", memory.read("a"))
        memory.remove("a")
        assertNull(memory.read("a"))
    }

    @Test
    fun blobFromAnotherKeyReadsAsNullAndIsDeleted() = runTest {

        EncryptedSecretStore(TaggedXorCipher(0x11), storage).write("session", "value")
        val otherDevice = EncryptedSecretStore(TaggedXorCipher(0x5A), storage)

        assertNull(otherDevice.read("session"))
        assertNull(storage.map["session"], "an undecryptable blob must be deleted")
    }

    @Test
    fun throwingCipherReadsAsNullDeletesTheBlobAndNeverLeaksItsMessage() = runTest {
        storage.map["k"] = Base64.encode(byteArrayOf(1, 2, 3))
        val broken = EncryptedSecretStore(ThrowingCipher(FAKE_SECRET_IN_MESSAGE), storage)

        assertNull(broken.read("k"))
        assertNull(storage.map["k"])
    }

    @Test
    fun aFailingDiscardStillReadsAsNull() = runTest {
        val storage = object : InMemoryStorage() {
            override suspend fun remove(key: String) = throw IllegalStateException(FAKE_SECRET_IN_MESSAGE)
        }
        storage.map["k"] = "not base64 at all!!!"
        assertNull(EncryptedSecretStore(XorCipher(), storage).read("k"))
    }

    @Test
    fun blobSwappedIntoAnotherSlotIsRejectedAndDeleted() = runTest {
        store.write("session", "session-value")
        store.write("password", "password-value")
        storage.map["password"] = storage.map.getValue("session")

        assertNull(store.read("password"))
        assertNull(storage.map["password"])
        assertEquals("session-value", store.read("session"))
    }

    @Test
    fun storageReadFailureReadsAsNull() = runTest {
        val broken = EncryptedSecretStore(XorCipher(), BrokenStorage { IllegalStateException(FAKE_SECRET_IN_MESSAGE) })
        assertNull(broken.read("k"))
    }

    @Test
    fun cancellationDuringStorageReadIsNotSwallowed() = runTest {
        val cancelling = EncryptedSecretStore(XorCipher(), BrokenStorage { CancellationException("cancelled") })
        assertFailsWith<CancellationException> { cancelling.read("k") }
    }

    @Test
    fun cipherFailureOnWriteDoesNotThrowAndStoresNothing() = runTest {
        val broken = EncryptedSecretStore(ThrowingCipher(FAKE_SECRET_IN_MESSAGE), storage)
        broken.write("k", "v")
        assertTrue(storage.map.isEmpty())
    }

    @Test
    fun storageFailureOnWriteOrRemoveDoesNotThrow() = runTest {
        val broken = EncryptedSecretStore(XorCipher(), BrokenStorage { IllegalStateException(FAKE_SECRET_IN_MESSAGE) })
        broken.write("k", "v")
        broken.remove("k")
    }

    @Test
    fun cancellationDuringWriteIsNotSwallowed() = runTest {
        val cancelling = EncryptedSecretStore(XorCipher(), BrokenStorage { CancellationException("cancelled") })
        assertFailsWith<CancellationException> { cancelling.write("k", "v") }
    }

    @Test
    fun sealAndOpenRunUnderTheSuppliedCipherContext() = runTest {
        val dispatcher = RecordingDispatcher()
        val cipher = ContextSpyCipher(XorCipher(), dispatcher)
        val spied = EncryptedSecretStore(cipher, InMemoryStorage(), cipherContext = dispatcher)

        spied.write("k", "v")
        assertEquals("v", spied.read("k"))

        assertEquals(listOf("encrypt" to true, "decrypt" to true), cipher.calls, "both ran inside the supplied context")
        assertEquals(2, dispatcher.dispatches)
    }

    @Test
    fun onlyTheCipherMovesStorageStaysWhereTheCallerIs() = runTest {
        val dispatcher = RecordingDispatcher()
        val spyStorage = ContextSpyStorage(dispatcher)
        val spied = EncryptedSecretStore(ContextSpyCipher(XorCipher(), dispatcher), spyStorage, cipherContext = dispatcher)

        spied.write("k", "v")
        spied.read("k")
        spied.remove("k")

        assertEquals(listOf("put", "get", "remove"), spyStorage.calls.map { it.first })
        assertTrue(spyStorage.calls.none { it.second }, "storage calls must not run inside the cipher context: ${spyStorage.calls}")
    }

    @Test
    fun aCipherFailureInTheSuppliedContextIsStillSwallowedAndTheBlobDeleted() = runTest {
        val dispatcher = RecordingDispatcher()
        val inMemory = InMemoryStorage()
        inMemory.map["k"] = Base64.encode(byteArrayOf(1, 2, 3))
        val spied = EncryptedSecretStore(ThrowingCipher(FAKE_SECRET_IN_MESSAGE), inMemory, cipherContext = dispatcher)

        assertNull(spied.read("k"))
        assertTrue(inMemory.map.isEmpty())
        spied.write("other", "v")
        assertTrue(inMemory.map.isEmpty())
    }
}

internal class RecordingDispatcher : CoroutineDispatcher() {
    var dispatches = 0
        private set
    var running = false
        private set

    override fun dispatch(context: CoroutineContext, block: Runnable) {
        dispatches++
        val before = running
        running = true
        try {
            block.run()
        } finally {
            running = before
        }
    }
}

internal class ContextSpyCipher(private val inner: SecretCipher, private val dispatcher: RecordingDispatcher) : SecretCipher {
    val calls = mutableListOf<Pair<String, Boolean>>()
    override fun encrypt(plain: ByteArray): ByteArray = inner.encrypt(plain).also { calls += "encrypt" to dispatcher.running }
    override fun decrypt(data: ByteArray): ByteArray = inner.decrypt(data).also { calls += "decrypt" to dispatcher.running }
}

internal class ContextSpyStorage(private val dispatcher: RecordingDispatcher) : InMemoryStorage() {
    val calls = mutableListOf<Pair<String, Boolean>>()
    override suspend fun get(key: String): String? = super.get(key).also { calls += "get" to dispatcher.running }
    override suspend fun put(key: String, value: String) { super.put(key, value); calls += "put" to dispatcher.running }
    override suspend fun remove(key: String) { super.remove(key); calls += "remove" to dispatcher.running }
}
