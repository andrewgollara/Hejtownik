package pl.hejtownik.core.auth

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import pl.hejtownik.core.CoreLogger

enum class WebSignInOutcome {
    Submitted,

    CredentialsRejected,

    Challenge,

    FormNotFound,

    TimedOut,
}

interface WebLoginDriver {
    suspend fun signIn(loginUrl: String, username: String, password: String): WebSignInOutcome

    suspend fun cookies(siteUrl: String, acceptCookie: (String) -> Boolean): Map<String, String>

    suspend fun clear()
}

class WebViewLoginStrategy(
    private val driver: WebLoginDriver,
    private val sessionStep: HejtoWebLogin,
    baseUrl: String = "https://www.hejto.pl",
    private val loginPath: String = "/logowanie",
    private val logger: CoreLogger = CoreLogger.None,
) : LoginStrategy {
    private val baseUrl: String = baseUrl.trimEnd('/')

    init {
        require(this.baseUrl.startsWith("https://") && this.baseUrl.length > "https://".length) { "baseUrl must be an https:// URL with a host" }
        require(loginPath.startsWith("/") && !loginPath.startsWith("//")) { "loginPath must be a path on the site" }
    }

    override suspend fun login(credentials: Credentials): LoginResult {
        return try {
            attempt(credentials)
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive()
            failure(e)
        } catch (e: Exception) {
            failure(e)
        } finally {

            withContext(NonCancellable) {
                try {
                    driver.clear()
                } catch (e: Exception) {
                    logger.log("webview login: clear failed ${e::class.simpleName}")
                }
            }
        }
    }

    private suspend fun attempt(credentials: Credentials): LoginResult {
        logger.log("webview login: start")
        val outcome = driver.signIn(baseUrl + loginPath, credentials.username, credentials.password)
        logger.log("webview login: page outcome $outcome")
        when (outcome) {
            WebSignInOutcome.Challenge -> return LoginResult.Err(LoginError.BotProtection)
            WebSignInOutcome.CredentialsRejected -> return LoginResult.Err(LoginError.InvalidCredentials)
            WebSignInOutcome.FormNotFound -> return LoginResult.Err(LoginError.FlowChanged("login form not found in the web view"))
            WebSignInOutcome.TimedOut -> return LoginResult.Err(LoginError.Network(LoginTransportException("web view login timed out")))
            WebSignInOutcome.Submitted -> Unit
        }
        val cookies = driver.cookies(baseUrl, HejtoWebLogin::isSessionCookieName).filterKeys(HejtoWebLogin::isSessionCookieName)
        logger.log("webview login: cookies=${cookies.keys}")
        if (cookies.keys.none { it != "sesscookie" }) return LoginResult.Err(LoginError.FlowChanged("web view sign-in set no session cookie"))
        return sessionStep.sessionFromCookies(cookies, credentials.username)
    }

    private fun failure(e: Exception): LoginResult = LoginResult.Err(LoginError.Network(LoginTransportException(e::class.simpleName ?: "Exception")))
}

class FallbackLoginStrategy(
    private val primary: LoginStrategy,
    private val fallback: LoginStrategy,
    private val logger: CoreLogger = CoreLogger.None,
    private val routed: () -> Boolean = { false },
) : LoginStrategy {
    override suspend fun renewFromCookies(session: Session): LoginResult? = primary.renewFromCookies(session)

    override suspend fun login(credentials: Credentials): LoginResult {
        val first = primary.login(credentials)
        if (first is LoginResult.Err && (first.error is LoginError.BotProtection || first.error is LoginError.FlowChanged)) {
            logger.log("login: primary strategy blocked, trying the web view")
            val second = fallback.login(credentials)

            if (routed() && first.error is LoginError.BotProtection && second is LoginResult.Err && second.error is LoginError.FlowChanged) return first
            return second
        }
        return first
    }
}
