package pl.hejtownik.android.quests.widget

import pl.hejtownik.android.quests.QuestNow
import pl.hejtownik.android.quests.userQuest
import pl.hejtownik.core.model.QuestStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

class QuestWidgetModelTest {

    private val now = QuestNow

    private fun running(progress: Int = 5, threshold: Int = 30, endsIn: kotlin.time.Duration = 3.hours, written: kotlin.time.Instant = now, failed: Boolean = false) =
        QuestWidgetSnapshot(QuestWidgetKind.Running, "ola", "Rozdaj 30 piorunów", progress, threshold, endsAt = now + endsIn, writtenAt = written, failed = failed)

    @Test
    fun aRunningQuestShowsItsNameProgressAndTimeLeft() {
        val model = QuestWidgetModel.of(running(), user = "ola", now = now)
        val fresh = assertIs<QuestWidgetModel.Fresh>(model)
        val content = assertIs<QuestWidgetContent.Running>(fresh.content)
        assertEquals("Rozdaj 30 piorunów", content.title)
        assertEquals(5, content.progress)
        assertEquals(30, content.threshold)
        assertEquals(3.hours, content.left)
        assertEquals(16, content.percent)
    }

    @Test
    fun theTimeLeftFollowsTheClockNotTheMomentTheSnapshotWasWritten() {
        val snapshot = running(endsIn = 3.hours)
        val later = QuestWidgetModel.of(snapshot, user = "ola", now = now + 90.minutes)
        assertEquals(90.minutes, assertIs<QuestWidgetContent.Running>(assertIs<QuestWidgetModel.Fresh>(later).content).left)
    }

    @Test
    fun aQuestThatEndedSinceTheSnapshotIsNeitherRunningNorAnOfferBecauseTheOfferTimeIsUnknown() {
        val model = QuestWidgetModel.of(running(endsIn = 1.hours), user = "ola", now = now + 2.hours)
        assertEquals(QuestWidgetModel.NoData(last = null, age = 2.hours), model)
    }

    @Test
    fun aSnapshotOfAnotherAccountIsAsGoodAsNone() {
        assertEquals(QuestWidgetModel.NoData(last = null, age = null), QuestWidgetModel.of(running(), user = "ala", now = now))
        val off = QuestWidgetSnapshot(QuestWidgetKind.Off, "ola", writtenAt = now)
        assertEquals(QuestWidgetModel.NoData(last = null, age = null), QuestWidgetModel.of(off, user = "ala", now = now))
    }

    @Test
    fun theOfferIsReadyOrWaitsForItsTime() {
        val idle = QuestWidgetSnapshot(QuestWidgetKind.Idle, "ola", offerAt = null, writtenAt = now)
        assertEquals(QuestWidgetModel.Fresh(QuestWidgetContent.Offer(wait = null)), QuestWidgetModel.of(idle, "ola", now))
        val waiting = idle.copy(offerAt = now + 2.hours)
        assertEquals(QuestWidgetModel.Fresh(QuestWidgetContent.Offer(wait = 2.hours)), QuestWidgetModel.of(waiting, "ola", now))
        assertEquals(QuestWidgetModel.Fresh(QuestWidgetContent.Offer(wait = null)), QuestWidgetModel.of(waiting, "ola", now + 3.hours))
    }

    @Test
    fun aGuestIsAskedToLogInWhateverIsStored() {
        assertEquals(QuestWidgetModel.SignedOut, QuestWidgetModel.of(running(), user = null, now = now))
        assertEquals(QuestWidgetModel.SignedOut, QuestWidgetModel.of(null, user = null, now = now))
    }

    @Test
    fun switchedOffQuestsAreSaidSo() {
        val off = QuestWidgetSnapshot(QuestWidgetKind.Off, "ola", writtenAt = now - 30.hours)
        assertEquals(QuestWidgetModel.QuestsOff, QuestWidgetModel.of(off, "ola", now))
    }

    @Test
    fun withoutASnapshotThereIsNoData() {
        assertEquals(QuestWidgetModel.NoData(last = null, age = null), QuestWidgetModel.of(null, user = "ola", now = now))
    }

    @Test
    fun aFailedReadKeepsTheLastValuesAndTheirAge() {
        val snapshot = running(written = now - 2.hours, failed = true)
        val model = assertIs<QuestWidgetModel.NoData>(QuestWidgetModel.of(snapshot, "ola", now))
        assertEquals(2.hours, model.age)
        assertEquals(5, assertIs<QuestWidgetContent.Running>(model.last).progress)
    }

    @Test
    fun aSnapshotOlderThanTwelveHoursIsStaleEvenWithoutAFailure() {
        assertIs<QuestWidgetModel.Fresh>(QuestWidgetModel.of(running(written = now - 11.hours), "ola", now))
        val stale = assertIs<QuestWidgetModel.NoData>(QuestWidgetModel.of(running(written = now - 13.hours), "ola", now))
        assertEquals(13.hours, stale.age)
    }

    @Test
    fun aClockThatWentBackwardsIsNotANegativeAge() {
        val model = assertIs<QuestWidgetModel.NoData>(QuestWidgetModel.of(running(written = now + 1.hours, failed = true), "ola", now))
        assertEquals(kotlin.time.Duration.ZERO, model.age)
    }

    @Test
    fun aThresholdOfZeroGivesAnEmptyBarNotADivision() {
        val content = assertIs<QuestWidgetContent.Running>(assertIs<QuestWidgetModel.Fresh>(QuestWidgetModel.of(running(progress = 4, threshold = 0), "ola", now)).content)
        assertEquals(0, content.percent)
    }

    @Test
    fun aQuestOverTheThresholdFillsTheBarAndNoMore() {
        val content = assertIs<QuestWidgetContent.Running>(assertIs<QuestWidgetModel.Fresh>(QuestWidgetModel.of(running(progress = 40, threshold = 30), "ola", now)).content)
        assertEquals(100, content.percent)
    }

    @Test
    fun aRunningQuestWithoutAnEndHasNoTimeLeft() {
        val snapshot = running().copy(endsAt = null)
        val content = assertIs<QuestWidgetContent.Running>(assertIs<QuestWidgetModel.Fresh>(QuestWidgetModel.of(snapshot, "ola", now)).content)
        assertNull(content.left)
    }

    @Test
    fun theSnapshotOfARunningQuestKeepsItsNameProgressAndEnd() {
        val quest = userQuest(uuid = "a", created = now - 2.hours, expires = now + 22.hours, progress = 7, threshold = 30, name = "Rozdaj 30 piorunów")
        val snapshot = QuestWidgetSnapshot.of(listOf(quest), "ola", questsOff = false, now = now)
        assertEquals(QuestWidgetKind.Running, snapshot.kind)
        assertEquals("Rozdaj 30 piorunów", snapshot.title)
        assertEquals("ola", snapshot.account)
        assertEquals(7, snapshot.progress)
        assertEquals(30, snapshot.threshold)
        assertEquals(now + 22.hours, snapshot.endsAt)
        assertEquals(now, snapshot.writtenAt)
        assertEquals(false, snapshot.failed)
    }

    @Test
    fun theSnapshotOfACompletedQuestWaitsForTheOfferTime() {
        val quest = userQuest(uuid = "a", status = QuestStatus.Completed, created = now - 2.hours, expires = now + 22.hours)
        val snapshot = QuestWidgetSnapshot.of(listOf(quest), "ola", questsOff = false, now = now)
        assertEquals(QuestWidgetKind.Idle, snapshot.kind)
        assertEquals(now + 4.hours, snapshot.offerAt)
        assertEquals("", snapshot.title)
    }

    @Test
    fun theSnapshotOfAnEmptyListIsAnOfferReadyNow() {
        val snapshot = QuestWidgetSnapshot.of(emptyList(), "ola", questsOff = false, now = now)
        assertEquals(QuestWidgetKind.Idle, snapshot.kind)
        assertNull(snapshot.offerAt)
    }

    @Test
    fun theSnapshotOfAnAccountWithQuestsOffSaysOffAndKeepsNoName() {
        val quest = userQuest(uuid = "a", created = now - 2.hours)
        val snapshot = QuestWidgetSnapshot.of(listOf(quest), "ola", questsOff = true, now = now)
        assertEquals(QuestWidgetKind.Off, snapshot.kind)
        assertEquals("", snapshot.title)
    }

    @Test
    fun aLongNameIsCutAtSixtyCharactersWithAnEllipsis() {
        val name = "Ż".repeat(100)
        val snapshot = QuestWidgetSnapshot.of(listOf(userQuest(name = name)), "ola", questsOff = false, now = now)
        assertEquals(60, snapshot.title.length)
        assertTrue(snapshot.title.endsWith("…"))
    }

    @Test
    fun aNameIsNeverCutInsideAPairOfSurrogates() {
        val name = "a".repeat(58) + "😀😀"
        val title = QuestWidgetSnapshot.cleanTitle(name)
        assertTrue(title.length <= 60)
        assertTrue(title.none { it.isHighSurrogate() } || title.endsWith("…").not() || title.dropLast(1).lastOrNull()?.isHighSurrogate() != true)
    }

    @Test
    fun aNameWithLineBreaksAndInvisibleCharactersIsOneCleanLine() {
        assertEquals("Rozdaj piorunów", QuestWidgetSnapshot.cleanTitle("  Rozdaj\n‮piorunów​  "))
    }

    @Test
    fun aNameThatLooksLikeMarkupIsDropped() {
        assertEquals("", QuestWidgetSnapshot.cleanTitle("<b>x</b>"))
        assertEquals("", QuestWidgetSnapshot.cleanTitle("{\"a\":1}"))
    }
}
