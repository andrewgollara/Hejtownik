package pl.hejtownik.core.repo

import pl.hejtownik.core.model.Quest
import pl.hejtownik.core.model.QuestStatus
import pl.hejtownik.core.model.UserQuest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class QuestPlanTest {
    private val t0 = Instant.parse("2026-12-20T10:00:00Z")

    private fun quest(
        status: QuestStatus,
        created: Instant? = t0,
        expires: Instant? = created?.plus(24.hours),
        progress: Int = 0,
        threshold: Int = 30,
    ) = UserQuest(uuid = "u", status = status, progress = progress, createdAt = created, expiredAt = expires, quest = Quest("n", "d", threshold, 30))

    @Test
    fun theCurrentQuestIsTheFirstActiveOneThatHasNotExpired() {
        val expiredButActive = quest(QuestStatus.Active, created = t0 - 30.hours)
        val running = quest(QuestStatus.Active)
        assertEquals(running, QuestPlan.current(listOf(expiredButActive, running), now = t0 + 1.hours))
        assertNull(QuestPlan.current(listOf(expiredButActive), now = t0 + 1.hours))
        assertNull(QuestPlan.current(listOf(quest(QuestStatus.Completed), quest(QuestStatus.Expired)), now = t0 + 1.hours))
        assertNull(QuestPlan.current(emptyList(), now = t0))
    }

    @Test
    fun anActiveQuestWithoutAnExpiryCountsAsRunning() {
        val q = quest(QuestStatus.Active, expires = null)
        assertEquals(q, QuestPlan.current(listOf(q), now = t0 + 100.hours))
    }

    @Test
    fun timeLeftCountsDownToTheExpiryAndNeverGoesBelowZero() {
        val q = quest(QuestStatus.Active)
        assertEquals(23.hours, QuestPlan.timeLeft(q, t0 + 1.hours))
        assertEquals(0.minutes, QuestPlan.timeLeft(q, t0 + 30.hours))
        assertNull(QuestPlan.timeLeft(quest(QuestStatus.Active, expires = null), t0))
    }

    @Test
    fun progressFractionIsClampedAndSafeForAZeroThreshold() {
        assertEquals(0.4f, QuestPlan.progressFraction(quest(QuestStatus.Active, progress = 12)), 0.0001f)
        assertEquals(1f, QuestPlan.progressFraction(quest(QuestStatus.Active, progress = 99)))
        assertEquals(0f, QuestPlan.progressFraction(quest(QuestStatus.Active, progress = 5, threshold = 0)))
        assertEquals(0f, QuestPlan.progressFraction(quest(QuestStatus.Active, progress = -3)))
    }

    @Test
    fun noQuestAtAllMeansAnOfferAtOnce() {
        assertEquals(QuestOffer.Now, QuestPlan.offer(emptyList(), t0))
    }

    @Test
    fun aRunningQuestMeansNoOffer() {
        assertEquals(QuestOffer.Running, QuestPlan.offer(listOf(quest(QuestStatus.Active)), t0 + 1.hours))
    }

    @Test
    fun anExpiredQuestMeansAnOfferAtOnce() {
        assertEquals(QuestOffer.Now, QuestPlan.offer(listOf(quest(QuestStatus.Expired)), t0 + 2.hours))
        assertEquals(QuestOffer.Now, QuestPlan.offer(listOf(quest(QuestStatus.Active)), t0 + 25.hours), "active but past its expiry")
    }

    @Test
    fun aCompletedQuestOffersTheNextOneSixHoursAfterItWasCreated() {
        val done = quest(QuestStatus.Completed)
        assertEquals(QuestOffer.At(t0 + 6.hours), QuestPlan.offer(listOf(done), t0 + 1.hours))
        assertEquals(QuestOffer.Now, QuestPlan.offer(listOf(done), t0 + 6.hours))
        assertEquals(QuestOffer.Now, QuestPlan.offer(listOf(done), t0 + 7.hours))
    }

    @Test
    fun theNewestQuestDecidesNotTheListOrder() {
        val old = quest(QuestStatus.Completed, created = t0 - 48.hours)
        val newest = quest(QuestStatus.Completed, created = t0)
        assertEquals(QuestOffer.At(t0 + 6.hours), QuestPlan.offer(listOf(old, newest), t0 + 1.hours))
        assertEquals(QuestOffer.At(t0 + 6.hours), QuestPlan.offer(listOf(newest, old), t0 + 1.hours))
    }

    @Test
    fun missingDatesOfferAtOnceAndLeaveTheAnswerToTheServer() {
        assertEquals(QuestOffer.Now, QuestPlan.offer(listOf(quest(QuestStatus.Completed, created = null)), t0))
        assertEquals(QuestOffer.Now, QuestPlan.offer(listOf(quest(QuestStatus.Unknown, created = null)), t0))
    }

    @Test
    fun anUnknownStatusWaitsTheSixHoursWhenItIsStillInsideItsWindow() {
        assertEquals(QuestOffer.At(t0 + 6.hours), QuestPlan.offer(listOf(quest(QuestStatus.Unknown)), t0 + 1.hours))
    }

    @Test
    fun reminderTimesComeFromTheOfferAndTheExpiry() {
        assertEquals(t0 + 21.hours, QuestPlan.endingReminderAt(quest(QuestStatus.Active)))
        assertNull(QuestPlan.endingReminderAt(quest(QuestStatus.Active, expires = null)))
        assertEquals(t0 + 6.hours, QuestPlan.offerReminderAt(QuestOffer.At(t0 + 6.hours), now = t0))
        assertNull(QuestPlan.offerReminderAt(QuestOffer.Now, now = t0), "already possible: nothing to wait for")
        assertNull(QuestPlan.offerReminderAt(QuestOffer.Running, now = t0))
    }
}
