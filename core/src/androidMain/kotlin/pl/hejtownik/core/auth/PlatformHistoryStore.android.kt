package pl.hejtownik.core.auth

import android.content.Context

class PlatformHistoryStore(context: Context) : SecretStore by EncryptedSecretStore(KeystoreAesGcmCipher(), DataStoreStorage.history(context))
