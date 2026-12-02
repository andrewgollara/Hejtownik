package pl.hejtownik.android.ui

import pl.hejtownik.android.R
import pl.hejtownik.core.auth.LoginError
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class LoginErrorTextTest {

    @Test
    fun everyLoginErrorKindHasItsOwnPolishMessage() {
        val kinds: List<LoginError> = listOf(
            LoginError.InvalidCredentials,
            LoginError.FlowChanged("callback answered 200"),
            LoginError.BotProtection,
            LoginError.RateLimited(null),
            LoginError.Network(RuntimeException("reset")),
        )
        val ids = kinds.map { loginErrorMessageRes(it) }
        assertEquals(ids.size, ids.toSet().size, "each kind maps to a distinct string resource")
        assertEquals(R.string.login_error_invalid_credentials, loginErrorMessageRes(LoginError.InvalidCredentials))
        assertEquals(R.string.login_error_flow_changed, loginErrorMessageRes(LoginError.FlowChanged("x")))
        assertEquals(R.string.login_error_bot_protection, loginErrorMessageRes(LoginError.BotProtection))
        assertEquals(R.string.login_error_rate_limited, loginErrorMessageRes(LoginError.RateLimited(null)))
        assertEquals(R.string.login_error_network, loginErrorMessageRes(LoginError.Network(RuntimeException("x"))))
    }

    @Test
    fun theMessageDependsOnTheTypeAloneNeverOnThePayload() {

        assertEquals(
            loginErrorMessageRes(LoginError.FlowChanged("one")),
            loginErrorMessageRes(LoginError.FlowChanged("two")),
        )
        assertEquals(
            loginErrorMessageRes(LoginError.Network(RuntimeException("a"))),
            loginErrorMessageRes(LoginError.Network(IllegalStateException("b"))),
        )
        assertNull(loginErrorMinutes(LoginError.Network(RuntimeException("a"))))
        assertNull(loginErrorMinutes(LoginError.FlowChanged("two")))
        assertNull(loginErrorMinutes(LoginError.InvalidCredentials))
        assertNull(loginErrorMinutes(LoginError.BotProtection))
    }

    private fun rateLimited(wait: Duration?) = LoginError.RateLimited(wait)

    @Test
    fun aRateLimitWithAWaitHintNamesTheMinutesInTheRightPolishForm() {

        assertEquals(R.string.login_error_rate_limited_minutes_one, loginErrorMessageRes(rateLimited(1.minutes)))
        assertEquals(R.string.login_error_rate_limited_minutes_few, loginErrorMessageRes(rateLimited(2.minutes)))
        assertEquals(R.string.login_error_rate_limited_minutes_few, loginErrorMessageRes(rateLimited(4.minutes)))
        assertEquals(R.string.login_error_rate_limited_minutes_many, loginErrorMessageRes(rateLimited(5.minutes)))
        assertEquals(R.string.login_error_rate_limited_minutes_many, loginErrorMessageRes(rateLimited(12.minutes)))
        assertEquals(R.string.login_error_rate_limited_minutes_many, loginErrorMessageRes(rateLimited(14.minutes)))
        assertEquals(R.string.login_error_rate_limited_minutes_few, loginErrorMessageRes(rateLimited(22.minutes)))
        assertEquals(R.string.login_error_rate_limited_minutes_many, loginErrorMessageRes(rateLimited(60.minutes)))
    }

    @Test
    fun theWaitIsRoundedUpToWholeMinutes() {
        assertEquals(1, loginErrorMinutes(rateLimited(1.seconds)), "never 0 minutes")
        assertEquals(1, loginErrorMinutes(rateLimited(30.seconds)))
        assertEquals(1, loginErrorMinutes(rateLimited(60.seconds)))
        assertEquals(2, loginErrorMinutes(rateLimited(61.seconds)))
        assertEquals(3, loginErrorMinutes(rateLimited(3.minutes)))
        assertEquals(60, loginErrorMinutes(rateLimited(1.hours)))
    }

    @Test
    fun aRateLimitWithoutAUsableHintFallsBackToTheGenericSentence() {
        for (wait in listOf(null, Duration.ZERO, (-5).seconds, Duration.INFINITE, 3.days)) {
            val error = rateLimited(wait)
            assertNull(loginErrorMinutes(error), "no minutes for $wait")
            assertEquals(R.string.login_error_rate_limited, loginErrorMessageRes(error), "generic sentence for $wait")
        }
    }

    @Test
    fun theSentencesAreTheOnesTheProductOwnerAsked() {

        val strings = File(checkNotNull(System.getProperty("user.dir")), "src/main/res/values/strings.xml").readText()
        fun text(name: String): String =
            checkNotNull(Regex("""<string name="$name">([^<]*)</string>""").find(strings)) { "missing string $name" }.groupValues[1]
        assertEquals("Nieprawidłowy login lub hasło", text("login_error_invalid_credentials"))
        assertEquals("Brak połączenia — spróbuj ponownie", text("login_error_network"))
        assertEquals("Hejto prosi o dodatkową weryfikację — spróbuj później", text("login_error_bot_protection"))
        assertEquals("Logowanie przestało działać — zaktualizuj aplikację", text("login_error_flow_changed"))
        assertEquals("Sesja wygasła — zaloguj się ponownie", text("login_session_expired"))
        assertEquals("Przeglądaj jako gość", text("login_browse_as_guest"))
        assertEquals("Zapamiętaj hasło", text("login_remember_label"))

        for (form in listOf("one", "few", "many")) {
            val sentence = text("login_error_rate_limited_minutes_$form")
            assertEquals(true, "%1\$s" in sentence && "%1\$d" !in sentence, "login_error_rate_limited_minutes_$form takes the count as text")
        }
    }
}
