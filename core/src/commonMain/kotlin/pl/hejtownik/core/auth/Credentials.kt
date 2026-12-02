package pl.hejtownik.core.auth

data class Credentials(val username: String, val password: String) {
    override fun toString(): String = "Credentials(username=$username, password=<redacted>)"
}
