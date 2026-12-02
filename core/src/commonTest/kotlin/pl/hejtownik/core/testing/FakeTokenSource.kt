package pl.hejtownik.core.testing

import pl.hejtownik.core.api.RefreshOutcome
import pl.hejtownik.core.api.TokenSource

class FakeTokenSource(
    var token: String? = null,
    var outcome: RefreshOutcome = RefreshOutcome.LoggedOut,
) : TokenSource {
    val refreshCalls = mutableListOf<String>()
    var accessTokenCalls = 0
        private set

    override suspend fun accessToken(): String? {
        accessTokenCalls++
        return token
    }

    override suspend fun refreshAfterUnauthorized(rejectedToken: String): RefreshOutcome {
        refreshCalls += rejectedToken
        val answer = outcome
        if (answer is RefreshOutcome.Refreshed) token = answer.accessToken
        return answer
    }
}
