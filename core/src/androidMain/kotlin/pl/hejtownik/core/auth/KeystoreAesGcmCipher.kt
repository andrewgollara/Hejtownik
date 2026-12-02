package pl.hejtownik.core.auth

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.InvalidKeyException
import java.security.KeyStore
import java.security.KeyStoreException
import java.security.ProviderException
import java.security.UnrecoverableKeyException
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

internal class KeystoreAesGcmCipher(private val alias: String = "pl.hejtownik.secrets") : SecretCipher {

    override fun encrypt(plain: ByteArray): ByteArray =
        try {
            AesGcmCipher(key()).encrypt(plain)
        } catch (e: Exception) {
            if (!isKeyProblem(e)) throw e
            deleteKey()
            AesGcmCipher(key()).encrypt(plain)
        }

    override fun decrypt(data: ByteArray): ByteArray = AesGcmCipher(key()).decrypt(data)

    private fun isKeyProblem(e: Exception): Boolean =
        e is InvalidKeyException ||
            e is UnrecoverableKeyException ||
            e is KeyStoreException ||
            e is ProviderException

    private fun key(): SecretKey = synchronized(LOCK) {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        generator.generateKey()
    }

    private fun deleteKey() = synchronized(LOCK) {
        try {
            KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }.deleteEntry(alias)
        } catch (e: Exception) {

        }
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"

        val LOCK = Any()
    }
}
