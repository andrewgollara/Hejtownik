@file:OptIn(ExperimentalTime::class)

package pl.hejtownik.core.auth

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import pl.hejtownik.core.CoreLogger
import pl.hejtownik.core.api.RefreshOutcome
import pl.hejtownik.core.api.TokenSource
import kotlin.coroutines.CoroutineContext
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

class SessionManager(
    private val loginStrategy: LoginStrategy,
    private val store: SessionStore,
    private val clock: Clock = Clock.System,
    private val logger: CoreLogger = CoreLogger.None,
    private val renewBefore: Duration = 24.hours,
    private val renewRetryInterval: Duration = 5.minutes,
    private val freshTokenWindow: Duration = 2.minutes,
    private val routed: () -> Boolean = { false },
    private val routeEpoch: () -> Int = { 0 },
    workContext: CoroutineContext = Dispatchers.Default,
) : TokenSource {

    init {
        require(renewRetryInterval.isPositive()) { "renewRetryInterval must be positive" }
        require(!freshTokenWindow.isNegative()) { "freshTokenWindow must not be negative" }
    }

    private val scope = CoroutineScope(workContext + SupervisorJob())

    private val _state = MutableStateFlow<SessionState>(SessionState.Unknown)
    val state: StateFlow<SessionState> = _state.asStateFlow()

    private val lock = Mutex()
    private var session: Session? = null

    private var issuedAt: Instant? = null

    private var resets = 0L

    private var logins = 0L
    private var flight: Flight? = null
    private var cooldown: Cooldown? = null

    private var noStoredPassword = false

    private var cookiesDead = false

    private var rejectedOnRoute: Int? = null

    suspend fun restore() {
        val found = lock.withLock {
            val stored = store.loadSession()
            voidWorkInFlight()
            session = stored
            issuedAt = null
            cooldown = null
            rejectedOnRoute = null
            noStoredPassword = false
            cookiesDead = false
            _state.value = if (stored == null) SessionState.LoggedOut(null) else SessionState.LoggedIn(stored.username, stored.expiresAt)
            stored != null
        }
        logger.log("session: restored ${if (found) "a session" else "nothing"}")
    }

    suspend fun login(credentials: Credentials, rememberPassword: Boolean = true): LoginResult {
        val startedAfterResets = lock.withLock { resets }
        val result = attemptLogin(credentials)
        if (result is LoginResult.Err) {
            logger.log("session: login failed with ${result.error::class.simpleName}")
            return result
        }
        result as LoginResult.Ok

        return withContext(NonCancellable) {
            lock.withLock {
                if (resets != startedAfterResets) {
                    logger.log("session: login result dropped, superseded")
                    return@withLock SUPERSEDED
                }
                logins++
                flight = null
                cooldown = null
                rejectedOnRoute = null
                noStoredPassword = !rememberPassword
                cookiesDead = false
                install(result.session)
                store.saveSession(result.session)
                if (rememberPassword) store.savePassword(credentials.password) else store.clearPassword()
                logger.log("session: login ok, remember=$rememberPassword")
                result
            }
        }
    }

    suspend fun logout() {
        withContext(NonCancellable) {
            lock.withLock {
                voidWorkInFlight()
                session = null
                issuedAt = null
                cooldown = null
                rejectedOnRoute = null
                noStoredPassword = false
                cookiesDead = false
                _state.value = SessionState.LoggedOut(null)
                store.clearSession()
                store.clearPassword()
            }
        }
        logger.log("session: logged out")
    }

    suspend fun hasStoredPassword(): Boolean = lock.withLock { store.loadPassword() != null }

    suspend fun forgetPassword() {
        withContext(NonCancellable) {
            lock.withLock {
                store.clearPassword()
                noStoredPassword = true
                cooldown = null
            }
        }
        logger.log("session: stored password forgotten")
    }

    override suspend fun accessToken(): String? {
        val renewal = lock.withLock {
            val current = session ?: return null
            flight ?: run {
                val now = clock.now()
                if (current.expiresAt - now >= renewBefore) return current.accessToken
                if (!proactiveRenewalAllowed(current, now)) return current.accessToken
                startFlight(current)
            }
        }
        renewal.done.await()

        return lock.withLock { session?.accessToken }
    }

    override suspend fun refreshAfterUnauthorized(rejectedToken: String): RefreshOutcome {
        val renewal = lock.withLock {
            val current = session ?: return RefreshOutcome.LoggedOut
            flight?.let { return@withLock it }
            if (current.accessToken != rejectedToken) return RefreshOutcome.Refreshed(current.accessToken)
            val now = clock.now()
            if (issuedRecently(now)) {

                endSession(LoginError.FlowChanged("the API rejected a token that was issued moments ago"))
                return RefreshOutcome.LoggedOut
            }
            if (!canRenew(current)) {
                endSession(null)
                return RefreshOutcome.LoggedOut
            }
            if (rejectionPending()) {

                endSession(LoginError.InvalidCredentials)
                return RefreshOutcome.Failed(LoginError.InvalidCredentials)
            }
            activeCooldown(now)?.let {

                if (it.error is LoginError.FlowChanged && routed()) endSession(it.error)
                return RefreshOutcome.Failed(it.error)
            }
            startFlight(current)
        }
        val outcome = renewal.done.await()
        return lock.withLock { answerFor(outcome, rejectedToken) }
    }



    private sealed interface Renewal {
        data object Renewed : Renewal
        data class Failed(val error: LoginError) : Renewal
        data object NoPassword : Renewal

        data object Discarded : Renewal
    }

    private class Flight(val startedAfterResets: Long, val startedAfterLogins: Long) {
        val done = CompletableDeferred<Renewal>()
    }

    private class Cooldown(val until: Instant, val wait: Duration, val error: LoginError)

    private fun startFlight(current: Session): Flight {
        val started = Flight(resets, logins)
        flight = started
        val job = scope.launch {
            var outcome: Renewal = Renewal.Discarded
            var unexpected = false
            try {
                outcome = attemptRenewal(started, current)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {


                unexpected = true
                logger.log("session: renewal aborted unexpectedly (${e::class.simpleName})")
            } finally {
                withContext(NonCancellable) {
                    lock.withLock {
                        if (flight === started) flight = null
                        if (unexpected && !isVoid(started)) {
                            cooldown = Cooldown(clock.now() + renewRetryInterval, renewRetryInterval, LoginError.Network(LoginTransportException("renewal aborted")))
                        }
                    }
                }
                started.done.complete(outcome)
            }
        }

        job.invokeOnCompletion { started.done.complete(Renewal.Discarded) }
        return started
    }

    private suspend fun attemptRenewal(started: Flight, current: Session): Renewal {
        var cookieError: LoginError? = null
        if (current.hasRenewalCookies()) {
            when (val viaCookies = attemptCookieRenewal(current)) {
                null -> Unit
                is LoginResult.Ok -> if (viaCookies.session.expiresAt > current.expiresAt) {
                    return settle(started) {
                        install(viaCookies.session)
                        store.saveSession(viaCookies.session)
                        cooldown = null
                        logger.log("session: renewed from cookies")
                        Renewal.Renewed
                    }
                } else {

                    logger.log("session: cookie renewal gave no later expiry")
                }
                is LoginResult.Err -> {
                    cookieError = viaCookies.error
                    logger.log("session: cookie renewal failed with ${viaCookies.error::class.simpleName}")

                    if (viaCookies.error is LoginError.RateLimited || viaCookies.error is LoginError.BotProtection) {
                        return settle(started) { renewalFailed(viaCookies.error) }
                    }
                }
            }
        }
        val password = store.loadPassword()
        if (password == null) {
            val transient = cookieError as? LoginError.Network
            if (transient != null) return settle(started) { renewalFailed(transient) }
            return settle(started) {
                noStoredPassword = true
                cookiesDead = true
                Renewal.NoPassword
            }
        }
        val result = attemptLogin(Credentials(current.username, password))
        return settle(started) {
            when (result) {
                is LoginResult.Ok -> {
                    install(result.session)
                    store.saveSession(result.session)
                    cooldown = null
                    logger.log("session: renewed")
                    Renewal.Renewed
                }
                is LoginResult.Err -> renewalFailed(result.error)
            }
        }
    }

    private suspend fun settle(started: Flight, commit: suspend () -> Renewal): Renewal =
        withContext(NonCancellable) {
            lock.withLock {
                if (flight === started) flight = null
                if (isVoid(started)) {
                    logger.log("session: renewal result dropped, superseded")
                    Renewal.Discarded
                } else {
                    commit()
                }
            }
        }

    private suspend fun renewalFailed(error: LoginError): Renewal {
        if (error is LoginError.InvalidCredentials && !routed()) {
            endSession(error)
        } else {
            if (error is LoginError.InvalidCredentials) rejectedOnRoute = routeEpoch()
            val wait = waitAfter(error)
            cooldown = Cooldown(clock.now() + wait, wait, error)
            logger.log("session: renewal failed with ${error::class.simpleName}, next automatic attempt in $wait")
        }
        return Renewal.Failed(error)
    }

    private suspend fun answerFor(outcome: Renewal, rejectedToken: String): RefreshOutcome {
        val current = session
        return when (outcome) {
            Renewal.Renewed, Renewal.Discarded ->
                current?.let { RefreshOutcome.Refreshed(it.accessToken) } ?: RefreshOutcome.LoggedOut
            is Renewal.Failed ->
                if (current != null && current.accessToken != rejectedToken) {
                    RefreshOutcome.Refreshed(current.accessToken)
                } else {

                    if (current != null && (outcome.error is LoginError.InvalidCredentials || (outcome.error is LoginError.FlowChanged && routed()))) endSession(outcome.error)
                    RefreshOutcome.Failed(outcome.error)
                }
            Renewal.NoPassword -> when {
                current == null -> RefreshOutcome.LoggedOut
                current.accessToken != rejectedToken -> RefreshOutcome.Refreshed(current.accessToken)
                else -> {
                    endSession(null)
                    RefreshOutcome.LoggedOut
                }
            }
        }
    }



    private fun canRenew(current: Session): Boolean = !noStoredPassword || (current.hasRenewalCookies() && !cookiesDead)

    private fun proactiveRenewalAllowed(current: Session, now: Instant): Boolean {
        if (!canRenew(current) || activeCooldown(now) != null || rejectionPending()) return false
        val sinceIssued = issuedAt?.let { now - it } ?: return true

        return sinceIssued.isNegative() || sinceIssued >= renewRetryInterval
    }

    private fun rejectionPending(): Boolean = rejectedOnRoute?.let { it == routeEpoch() && routed() } == true

    private fun activeCooldown(now: Instant): Cooldown? {
        val current = cooldown ?: return null


        return current.takeIf { now < it.until && it.until - now <= it.wait }
    }

    private fun issuedRecently(now: Instant): Boolean {
        val sinceIssued = issuedAt?.let { now - it } ?: return false
        return !sinceIssued.isNegative() && sinceIssued < freshTokenWindow
    }

    private fun waitAfter(error: LoginError): Duration = when (error) {
        is LoginError.RateLimited -> maxOf(renewRetryInterval, minOf(error.retryAfter ?: Duration.ZERO, MAX_RETRY_AFTER))
        else -> renewRetryInterval
    }

    private fun voidWorkInFlight() {
        resets++
        flight = null
    }

    private fun isVoid(started: Flight): Boolean = started.startedAfterResets != resets || started.startedAfterLogins != logins

    private fun install(newSession: Session) {
        session = newSession
        issuedAt = clock.now()
        _state.value = SessionState.LoggedIn(newSession.username, newSession.expiresAt)
    }

    private suspend fun endSession(reason: LoginError?) {
        session = null
        issuedAt = null
        cooldown = null
        rejectedOnRoute = null
        _state.value = SessionState.LoggedOut(reason)
        store.clearSession()
        store.clearPassword()
        logger.log("session: ended (${reason?.let { it::class.simpleName } ?: "no reason"})")
    }

    private suspend fun attemptLogin(credentials: Credentials): LoginResult =
        try {
            loginStrategy.login(credentials)
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive()
            transportFailure(e)
        } catch (e: Exception) {
            transportFailure(e)
        }

    private suspend fun attemptCookieRenewal(current: Session): LoginResult? =
        try {
            loginStrategy.renewFromCookies(current)
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive()
            transportFailure(e)
        } catch (e: Exception) {
            transportFailure(e)
        }

    private fun Session.hasRenewalCookies(): Boolean = cookies.keys.any { it != "sesscookie" && HejtoWebLogin.isSessionCookieName(it) }

    private fun transportFailure(e: Exception): LoginResult =
        LoginResult.Err(LoginError.Network(LoginTransportException(e::class.simpleName ?: "Exception")))

    private companion object {
        val MAX_RETRY_AFTER = 1.hours
        val SUPERSEDED: LoginResult = LoginResult.Err(LoginError.Network(LoginTransportException("login superseded")))
    }
}
