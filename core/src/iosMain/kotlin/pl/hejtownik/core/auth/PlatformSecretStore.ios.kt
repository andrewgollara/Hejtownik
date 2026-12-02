package pl.hejtownik.core.auth

actual class PlatformSecretStore(service: String = "pl.hejtownik.core") :
    SecretStore by KeychainSecretStore(service)
