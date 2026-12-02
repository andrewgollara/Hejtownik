package pl.hejtownik.android.interact

import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.LoginError
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds

class WriteOutcomeTest {

    private fun outcome(error: ApiError, wantsOn: Boolean = true) = ApiResult.Err(error).toOutcome(wantsOn)

    @Test
    fun aSuccessIsDone() {
        assertEquals(WriteOutcome.Done, ApiResult.Ok(Unit).toOutcome(wantsOn = true))
        assertEquals(WriteOutcome.Done, ApiResult.Ok(Unit).toOutcome(wantsOn = false))
    }

    @Test
    fun alreadyDoneOnTheServerIsASuccessWhenTurningOn() {

        assertEquals(WriteOutcome.Done, outcome(ApiError.Conflict, wantsOn = true))
    }

    @Test
    fun notThereOnTheServerIsASuccessWhenTurningOff() {

        assertEquals(WriteOutcome.Done, outcome(ApiError.NotFound, wantsOn = false))
    }

    @Test
    fun theOtherWayRoundThoseAreRealFailures() {

        assertEquals(WriteOutcome.Failed(FailureReason.Other), outcome(ApiError.NotFound, wantsOn = true))
        assertEquals(WriteOutcome.Failed(FailureReason.Other), outcome(ApiError.Conflict, wantsOn = false))
    }

    @Test
    fun anEndedSessionNeedsALoginAndIsNoFailureToExplain() {
        assertEquals(WriteOutcome.LoginNeeded, outcome(ApiError.Unauthorized))
        assertEquals(WriteOutcome.LoginNeeded, outcome(ApiError.LoginFailed(LoginError.InvalidCredentials)))
    }

    @Test
    fun everyOtherErrorIsAFailureWithAReasonDecidedByItsType() {
        assertEquals(WriteOutcome.Failed(FailureReason.Network), outcome(ApiError.Network(IOException("offline"))))
        assertEquals(WriteOutcome.Failed(FailureReason.RateLimited), outcome(ApiError.RateLimited(5.seconds)))
        assertEquals(WriteOutcome.Failed(FailureReason.Server), outcome(ApiError.Server(503)))
        assertEquals(WriteOutcome.Failed(FailureReason.Forbidden), outcome(ApiError.Forbidden))
        assertEquals(WriteOutcome.Failed(FailureReason.Other), outcome(ApiError.Validation("too short")))
        assertEquals(WriteOutcome.Failed(FailureReason.Other), outcome(ApiError.Decoding("/x", "bad")))
        assertEquals(WriteOutcome.Failed(FailureReason.Other), outcome(ApiError.Locked))
    }

    @Test
    fun theReasonOfAnErrorIsItsTypeNeverItsText() {

        assertEquals(
            ApiError.Network(IOException("a secret token in a URL")).toFailureReason(),
            ApiError.Network(IllegalStateException("something else")).toFailureReason(),
        )
    }

    @Test
    fun creatingSomethingNewIsNeverDoneByAnAlreadyDoneAnswer() {

        assertEquals(WriteOutcome.Done, ApiResult.Ok(Unit).toCreateOutcome())
        assertEquals(WriteOutcome.Failed(FailureReason.Other), ApiResult.Err(ApiError.Conflict).toCreateOutcome())
        assertEquals(WriteOutcome.Failed(FailureReason.Other), ApiResult.Err(ApiError.NotFound).toCreateOutcome())
        assertEquals(WriteOutcome.Failed(FailureReason.Other), ApiResult.Err(ApiError.Validation("za krótki")).toCreateOutcome())
        assertEquals(WriteOutcome.LoginNeeded, ApiResult.Err(ApiError.Unauthorized).toCreateOutcome())
        assertEquals(WriteOutcome.LoginNeeded, ApiResult.Err(ApiError.LoginFailed(LoginError.InvalidCredentials)).toCreateOutcome())
        assertEquals(WriteOutcome.Failed(FailureReason.RateLimited), ApiResult.Err(ApiError.RateLimited(null)).toCreateOutcome())
    }
}
