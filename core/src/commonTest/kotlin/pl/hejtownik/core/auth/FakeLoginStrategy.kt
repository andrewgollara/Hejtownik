@file:OptIn(ExperimentalTime::class)

package pl.hejtownik.core.auth

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.yield
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

internal const val FAKE_OTHER_PASS = "n3w-fake-passw0rd"

internal class FakeClock(var current: Instant) : Clock {
    override fun now(): Instant = current
}

internal class FakeLoginStrategy(vararg answers: LoginResult) : LoginStrategy {
    private val queue = answers.toMutableList()
    val calls = mutableListOf<Credentials>()

    var renewal: LoginResult? = null
    val renewCalls = mutableListOf<Session>()

    override suspend fun renewFromCookies(session: Session): LoginResult? {
        renewCalls += session
        yield()
        return renewal
    }

    override suspend fun login(credentials: Credentials): LoginResult {
        calls += credentials
        yield()
        return if (queue.size > 1) queue.removeAt(0) else queue.first()
    }
}

internal class ControllableLoginStrategy : LoginStrategy {
    val calls = mutableListOf<Credentials>()
    private val gates = mutableListOf<CompletableDeferred<LoginResult>>()
    private val arrivals = Channel<Unit>(Channel.UNLIMITED)

    override suspend fun login(credentials: Credentials): LoginResult {
        val gate = CompletableDeferred<LoginResult>()
        calls += credentials
        gates += gate
        arrivals.trySend(Unit)
        return gate.await()
    }

    suspend fun awaitCall() = arrivals.receive()

    fun complete(result: LoginResult, index: Int = 0) {
        gates[index].complete(result)
    }
}

internal class CountingSecretStore : SecretStore {
    private val values = mutableMapOf<String, String>()
    var writes = 0
        private set

    val keys: Set<String> get() = values.keys.toSet()

    override suspend fun read(key: String): String? = values[key]

    override suspend fun write(key: String, value: String) {
        writes++
        values[key] = value
    }

    override suspend fun remove(key: String) {
        values.remove(key)
    }
}

internal fun sessionExpiringAt(expiresAtMillis: Long, token: String = "t1", username: String = "kasia"): Session =
    Session(accessToken = token, refreshToken = null, expiresAtEpochMillis = expiresAtMillis, username = username)

internal fun sessionWithCookies(expiresAtMillis: Long, token: String = "t1", username: String = "kasia"): Session =
    sessionExpiringAt(expiresAtMillis, token, username).copy(
        cookies = mapOf("__Secure-authjs.session-token" to "OLD-COOKIE", "sesscookie" to "lb"),
    )
