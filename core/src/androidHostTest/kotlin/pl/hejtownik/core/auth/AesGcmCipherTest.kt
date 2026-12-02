package pl.hejtownik.core.auth

import kotlinx.coroutines.test.runTest
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AesGcmCipherTest {

    private fun newKey(): SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    private val key = newKey()
    private val cipher = AesGcmCipher(key)
    private val plain = "zażółć gęślą jaźń p%6m*V!\"a@U H".encodeToByteArray()

    @Test
    fun roundTrips() {
        assertContentEquals(plain, cipher.decrypt(cipher.encrypt(plain)))
        assertContentEquals(ByteArray(0), cipher.decrypt(cipher.encrypt(ByteArray(0))))
    }

    @Test
    fun ciphertextIsTwelveByteIvPlusPayloadPlusSixteenByteTag() {
        assertEquals(12 + plain.size + 16, cipher.encrypt(plain).size)
    }

    @Test
    fun twoEncryptionsOfTheSamePlaintextDiffer() {
        val first = cipher.encrypt(plain)
        val second = cipher.encrypt(plain)
        assertFalse(first.contentEquals(second))
        assertFalse(first.copyOfRange(0, 12).contentEquals(second.copyOfRange(0, 12)), "the IV must be fresh every time")
    }

    @Test
    fun manyEncryptionsNeverRepeatAnIv() {
        val ivs = List(500) { cipher.encrypt(plain).copyOfRange(0, 12).toList() }.toSet()
        assertEquals(500, ivs.size)
    }

    @Test
    fun ivIsTheTwelveByteGcmNonceOfTheBlob() {

        val blob = cipher.encrypt(plain)
        val jce = Cipher.getInstance("AES/GCM/NoPadding")
        jce.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, blob, 0, 12))
        assertContentEquals(plain, jce.doFinal(blob, 12, blob.size - 12))
    }

    @Test
    fun ciphertextDoesNotContainThePlaintext() {
        val blob = cipher.encrypt("PLAINTEXT-SECRET".encodeToByteArray())
        assertFalse(String(blob, Charsets.ISO_8859_1).contains("PLAINTEXT-SECRET"))
    }

    @Test
    fun aFlippedCiphertextByteFailsDecryption() {
        val blob = cipher.encrypt(plain)
        blob[12 + 3] = (blob[12 + 3].toInt() xor 0x01).toByte()
        assertFailsWith<AEADBadTagException> { cipher.decrypt(blob) }
    }

    @Test
    fun aFlippedTagByteFailsDecryption() {
        val blob = cipher.encrypt(plain)
        blob[blob.lastIndex] = (blob[blob.lastIndex].toInt() xor 0x80).toByte()
        assertFailsWith<AEADBadTagException> { cipher.decrypt(blob) }
    }

    @Test
    fun aFlippedIvByteFailsDecryption() {
        val blob = cipher.encrypt(plain)
        blob[0] = (blob[0].toInt() xor 0x01).toByte()
        assertFailsWith<AEADBadTagException> { cipher.decrypt(blob) }
    }

    @Test
    fun anotherKeyCannotDecrypt() {
        val blob = cipher.encrypt(plain)
        assertFailsWith<AEADBadTagException> { AesGcmCipher(newKey()).decrypt(blob) }
    }

    @Test
    fun truncatedOrEmptyInputIsRejected() {
        assertFailsWith<IllegalArgumentException> { cipher.decrypt(ByteArray(0)) }
        assertFailsWith<IllegalArgumentException> { cipher.decrypt(ByteArray(12 + 15)) }
        val blob = cipher.encrypt(plain)
        assertFailsWith<AEADBadTagException> { cipher.decrypt(blob.copyOfRange(0, blob.size - 1)) }
    }

    @Test
    fun aBlobBuiltWithASixteenByteIvIsNotAccepted() {

        val iv = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val jce = Cipher.getInstance("AES/GCM/NoPadding")
        jce.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        val blob = iv + jce.doFinal(plain)
        assertFailsWith<AEADBadTagException> { cipher.decrypt(blob) }
    }

    @Test
    fun encryptedSecretStoreOverAesGcmRoundTripsAndHidesPlaintext() = runTest {
        val storage = InMemoryStorage()
        val store = EncryptedSecretStore(cipher, storage)
        store.write("session", "ACCESS-TOKEN")
        assertEquals("ACCESS-TOKEN", store.read("session"))
        assertFalse("ACCESS-TOKEN" in storage.map.getValue("session"))
    }

    @Test
    fun encryptedSecretStoreOverAesGcmDropsATamperedBlob() = runTest {
        val storage = InMemoryStorage()
        val store = EncryptedSecretStore(cipher, storage)
        store.write("session", "ACCESS-TOKEN")
        val blob = java.util.Base64.getDecoder().decode(storage.map.getValue("session"))
        blob[blob.lastIndex] = (blob[blob.lastIndex].toInt() xor 0x01).toByte()
        storage.map["session"] = java.util.Base64.getEncoder().encodeToString(blob)

        assertNull(store.read("session"))
        assertNull(storage.map["session"])
    }

    @Test
    fun encryptedSecretStoreOverAesGcmRejectsABlobMovedToAnotherSlot() = runTest {
        val storage = InMemoryStorage()
        val store = EncryptedSecretStore(cipher, storage)
        store.write("session", "ACCESS-TOKEN")
        store.write("password", "hunter2")
        storage.map["password"] = storage.map.getValue("session")

        assertNull(store.read("password"))
        assertEquals("ACCESS-TOKEN", store.read("session"))
    }

    @Test
    fun theSameValueEncryptsToDifferentStoredBlobsEachTime() = runTest {
        val storage = InMemoryStorage()
        val store = EncryptedSecretStore(cipher, storage)
        store.write("k", "v")
        val first = storage.map.getValue("k")
        store.write("k", "v")
        assertNotEquals(first, storage.map.getValue("k"))
        assertTrue(store.read("k") == "v")
    }
}
