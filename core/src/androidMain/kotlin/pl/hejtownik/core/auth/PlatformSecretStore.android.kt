package pl.hejtownik.core.auth

import android.content.Context

actual class PlatformSecretStore(context: Context) :
    SecretStore by EncryptedSecretStore(KeystoreAesGcmCipher(), DataStoreStorage(context))
