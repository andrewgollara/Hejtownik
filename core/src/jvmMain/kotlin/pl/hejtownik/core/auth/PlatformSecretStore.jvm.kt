package pl.hejtownik.core.auth

actual class PlatformSecretStore : SecretStore by InMemorySecretStore()
