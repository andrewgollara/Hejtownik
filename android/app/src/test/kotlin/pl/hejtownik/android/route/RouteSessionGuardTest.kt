package pl.hejtownik.android.route

import pl.hejtownik.android.stripKotlinComments
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RouteSessionGuardTest {

    private val appDir = File(checkNotNull(System.getProperty("user.dir"))).also {
        check(File(it, "build.gradle.kts").exists()) { "expected working dir android/app, got $it" }
    }
    private val repoRoot = checkNotNull(appDir.parentFile?.parentFile)

    private val roots = listOf(
        "android/app/src/main", "android/app/src/debug", "android/app/src/release", "android/app/src/github", "android/app/src/play",
        "android/designsystem/src/main",
        "core/src/commonMain", "core/src/androidMain", "core/src/jvmMain", "core/src/iosMain",
    )

    private fun sources(): List<File> = roots.flatMap { root ->
        File(repoRoot, root).takeIf { it.isDirectory }?.walkTopDown()?.filter { it.isFile && it.extension == "kt" }?.toList().orEmpty()
    }

    private fun File.relative() = relativeTo(repoRoot).invariantSeparatorsPath

    private fun File.code() = stripKotlinComments(readText())

    private fun filesMatching(pattern: Regex): Set<String> = sources().filter { pattern.containsMatchIn(it.code()) }.map { it.relative() }.toSet()

    @Test
    fun onlyTheSessionStoreAndManagerDeleteAStoredSessionOrPassword() {
        assertTrue(sources().size > 100, "the scan must reach the sources")
        assertEquals(
            setOf(
                "core/src/commonMain/kotlin/pl/hejtownik/core/auth/SessionManager.kt",
                "core/src/commonMain/kotlin/pl/hejtownik/core/auth/SessionStore.kt",
            ),
            filesMatching(Regex("""\b(clearSession|clearPassword)\(""")),
        )
    }

    @Test
    fun onlyAPersonsOwnTapEndsASessionFromOutsideTheManager() {
        assertEquals(
            setOf(
                "android/app/src/main/kotlin/pl/hejtownik/android/root/RootViewModel.kt",
                "core/src/commonMain/kotlin/pl/hejtownik/core/auth/SessionManager.kt",
                "core/src/iosMain/kotlin/pl/hejtownik/core/ios/HejtownikIos.kt",
            ),
            filesMatching(Regex("""\.logout\(\)|fun logout\(""")),
        )
    }

    @Test
    fun theManagerEndsASessionInSevenNamedPlacesAndARoutedRenewalIsNotOneOfThem() {
        val code = File(repoRoot, "core/src/commonMain/kotlin/pl/hejtownik/core/auth/SessionManager.kt").let { stripKotlinComments(it.readText()) }
        val calls = Regex("""\bendSession\(""").findAll(code).count() - 1
        assertEquals(
            7,
            calls,
            "SessionManager.endSession deletes the session, its cookies and the stored password. It may be called from exactly these seven places: " +
                "(1) a token issued moments ago is refused by the API; (2) a 401 and no way left to renew; (3) a 401 that finds a pending routed rejection of the password; " +
                "(4) a 401 inside the pause of a routed definite FlowChanged; (5) an un-routed automatic renewal rejected as a wrong password; " +
                "(6) answerFor: a 401 and a renewal rejected (or, routed, definitely FlowChanged); (7) answerFor: a 401 and the cookies are dead with no password. " +
                "Every one of them needs a real API 401 except (5), which has no route in between. If you add an eighth, a refusal, a challenge, a timeout or an unreachable route " +
                "(Tor, a proxy) could log people out: prove it cannot, then update this count and the list.",
        )

        assertTrue("if (error is LoginError.InvalidCredentials && !routed())" in code, "an un-routed rejection ends the session, a routed one is only pending")
        assertTrue("|| rejectionPending()" in code, "a pending rejection stops every further automatic password attempt")

        val accessToken = code.substring(code.indexOf("override suspend fun accessToken()"), code.indexOf("override suspend fun refreshAfterUnauthorized"))
        assertTrue("endSession(" !in accessToken, "the proactive path (and so every worker that asks for a token) never ends a session")
    }

    @Test
    fun theAppHandsTheRouteToTheSessionManager() {
        val code = File(repoRoot, "android/app/src/main/kotlin/pl/hejtownik/android/di/AppModule.kt").let { stripKotlinComments(it.readText()) }
        assertTrue(
            "authModule(secretStore, userAgent, route = route)" in code,
            "authModule defaults to RoutePolicy.Off: without `route = route` the session rules of a routed app silently become the un-routed ones",
        )
    }

    @Test
    fun aRefusalInFrontOfTheLoginFlowIsNeverAVerdictOnTheFlowOrTheCookies() {
        val code = File(repoRoot, "core/src/commonMain/kotlin/pl/hejtownik/core/auth/HejtoWebLogin.kt").let { stripKotlinComments(it.readText()) }
        assertTrue("response.status == HttpStatusCode.Forbidden ||" in code && "challenged -> LoginError.BotProtection" in code, "a 403 of any kind is a refusal in front of the login, never a changed flow or dead cookies")
        val api = File(repoRoot, "core/src/commonMain/kotlin/pl/hejtownik/core/api/HejtoApi.kt").let { stripKotlinComments(it.readText()) }
        assertTrue("outcome.error.toApiError()" in api, "a renewal that got no answer is not 'log in again'")
        assertEquals(1, Regex("""ApiError\.LoginFailed\(""").findAll(api).count(), "LoginFailed is built in one place, for a verdict about the login")
    }

    @Test
    fun theDirectRouteIsNamedOnlyWhereAReviewerHasSeenIt() {


        assertEquals(
            setOf(
                "android/app/src/main/kotlin/pl/hejtownik/android/messages/MessagePollRunner.kt",
                "android/app/src/main/kotlin/pl/hejtownik/android/quests/reminder/QuestReminderRunner.kt",
                "android/app/src/main/kotlin/pl/hejtownik/android/quests/widget/QuestWidgetRunner.kt",
                "android/app/src/main/kotlin/pl/hejtownik/android/route/RouteSwitcher.kt",
                "android/app/src/main/kotlin/pl/hejtownik/android/route/TorModuleManager.kt",
                "android/app/src/main/kotlin/pl/hejtownik/android/settings/SettingsViewModel.kt",
                "core/src/commonMain/kotlin/pl/hejtownik/core/di/AuthModule.kt",
                "core/src/commonMain/kotlin/pl/hejtownik/core/di/CoreModule.kt",
                "core/src/commonMain/kotlin/pl/hejtownik/core/platform/Platform.kt",
                "core/src/commonMain/kotlin/pl/hejtownik/core/route/RouteProbe.kt",
            ),
            filesMatching(Regex("""RoutePolicy\.Off""")),
        )
        assertEquals(
            setOf("android/app/src/main/kotlin/pl/hejtownik/android/di/AppModule.kt", "core/src/commonMain/kotlin/pl/hejtownik/core/route/RouteProbe.kt"),
            filesMatching(Regex("""directClient\(""")),
        )
        assertEquals(
            setOf("android/app/src/main/kotlin/pl/hejtownik/android/route/RouteSettingsViewModel.kt", "core/src/commonMain/kotlin/pl/hejtownik/core/route/RouteProbe.kt"),
            filesMatching(Regex("""\.withoutRoute\(\)|fun withoutRoute\(""")),
        )
    }
}
