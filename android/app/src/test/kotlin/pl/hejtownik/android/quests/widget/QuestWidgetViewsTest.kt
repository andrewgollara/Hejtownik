package pl.hejtownik.android.quests.widget

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.FrameLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.hejtownik.android.MainActivity
import pl.hejtownik.android.R
import pl.hejtownik.android.messages.notify.PendingIntentSpec
import pl.hejtownik.android.messages.notify.PendingIntents
import pl.hejtownik.android.screenshots.GoldenDir
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class QuestWidgetViewsTest {

    private fun context(): Context = ApplicationProvider.getApplicationContext()

    private fun night(on: Boolean) {
        RuntimeEnvironment.setQualifiers(if (on) "+night" else "+notnight")
    }

    private fun render(model: QuestWidgetModel, widthDp: Int = 320, heightDp: Int = 76): View {
        val context = context()
        val remote = QuestWidgetViews(context, PendingIntents(context)).build(model)
        val view = remote.apply(context, FrameLayout(context))
        val density = context.resources.displayMetrics.density
        val width = (widthDp * density).toInt()
        val height = (heightDp * density).toInt()
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, width, height)
        return view
    }

    private fun View.text(id: Int) = findViewById<TextView>(id)

    private fun View.visible(id: Int) = findViewById<View>(id).visibility == View.VISIBLE

    private fun shot(view: View, name: String) {
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        bitmap.captureRoboImage(
            filePath = "$GoldenDir/widget-quest-$name.png",
            roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01f)),
        )
    }

    private val now = kotlin.time.Instant.parse("2026-12-21T12:00:00Z")
    private val running = QuestWidgetContent.Running("Rozdaj 30 piorunów", 5, 30, 16, 3.hours)
    private val states: Map<String, QuestWidgetModel> = linkedMapOf(
        "running" to QuestWidgetModel.Fresh(running),
        "offer-ready" to QuestWidgetModel.Fresh(QuestWidgetContent.Offer(null)),
        "offer-wait" to QuestWidgetModel.Fresh(QuestWidgetContent.Offer(2.hours + 10.minutes)),
        "signed-out" to QuestWidgetModel.SignedOut,
        "off" to QuestWidgetModel.QuestsOff,
        "no-data" to QuestWidgetModel.NoData(null, null),
        "stale" to QuestWidgetModel.NoData(running, 2.hours),
    )

    @Test
    fun aRunningQuestShowsNameCountBarAndTimeLeft() {
        val view = render(QuestWidgetModel.Fresh(running))
        assertEquals("Rozdaj 30 piorunów", view.text(R.id.widget_title).text.toString())
        assertEquals("5 z 30", view.text(R.id.widget_count).text.toString())
        assertEquals("jeszcze 3 h", view.text(R.id.widget_status).text.toString())
        assertTrue(view.visible(R.id.widget_bar))
        assertTrue(!view.visible(R.id.widget_bar_dim))
        assertEquals(16, view.findViewById<ProgressBar>(R.id.widget_bar).progress)
        assertEquals(100, view.findViewById<ProgressBar>(R.id.widget_bar).max)
        assertEquals("Rozdaj 30 piorunów. Postęp: 5 z 30. jeszcze 3 h", view.findViewById<View>(R.id.widget_root).contentDescription.toString())
    }

    @Test
    fun timeLeftIsInHoursAndMinutesOrMinutes() {
        assertEquals("jeszcze 1 h 5 min", render(QuestWidgetModel.Fresh(running.copy(left = 65.minutes))).text(R.id.widget_status).text.toString())
        assertEquals("jeszcze 25 min", render(QuestWidgetModel.Fresh(running.copy(left = 25.minutes))).text(R.id.widget_status).text.toString())
        assertTrue(!render(QuestWidgetModel.Fresh(running.copy(left = null))).visible(R.id.widget_status))
    }

    @Test
    fun aNameLessQuestIsCalledSo() {
        assertEquals("Wyzwanie bez nazwy", render(QuestWidgetModel.Fresh(running.copy(title = ""))).text(R.id.widget_title).text.toString())
    }

    @Test
    fun theOfferIsReadyOrWaits() {
        val ready = render(QuestWidgetModel.Fresh(QuestWidgetContent.Offer(null)))
        assertEquals("Można rozpocząć nowe", ready.text(R.id.widget_title).text.toString())
        assertTrue(!ready.visible(R.id.widget_bar) && !ready.visible(R.id.widget_count))
        val waiting = render(QuestWidgetModel.Fresh(QuestWidgetContent.Offer(2.hours + 10.minutes)))
        assertEquals("Kolejne wyzwanie", waiting.text(R.id.widget_title).text.toString())
        assertEquals("za 2 h 10 min", waiting.text(R.id.widget_status).text.toString())
    }

    @Test
    fun aGuestIsToldToLogIn() {
        assertEquals("Zaloguj się", render(QuestWidgetModel.SignedOut).text(R.id.widget_title).text.toString())
    }

    @Test
    fun switchedOffQuestsAreSaidSo() {
        assertEquals("Wyzwania wyłączone", render(QuestWidgetModel.QuestsOff).text(R.id.widget_title).text.toString())
    }

    @Test
    fun noDataIsSaidSoAndStaleValuesAreGreyedWithTheirAge() {
        val none = render(QuestWidgetModel.NoData(null, null))
        assertEquals("Brak danych", none.text(R.id.widget_title).text.toString())
        val stale = render(QuestWidgetModel.NoData(running, 2.hours))
        assertEquals("Rozdaj 30 piorunów", stale.text(R.id.widget_title).text.toString())
        assertEquals("Brak danych, sprzed 2 h", stale.text(R.id.widget_status).text.toString())
        assertTrue(stale.visible(R.id.widget_bar_dim) && !stale.visible(R.id.widget_bar))
        val dim = context().getColor(R.color.widget_text_dim)
        assertEquals(dim, stale.text(R.id.widget_title).currentTextColor)
        assertEquals(dim, stale.text(R.id.widget_count).currentTextColor)
        assertTrue(stale.findViewById<View>(R.id.widget_root).contentDescription.toString().contains("Brak danych, sprzed 2 h"))
        val fresh = render(QuestWidgetModel.Fresh(running))
        assertEquals(context().getColor(R.color.widget_text), fresh.text(R.id.widget_title).currentTextColor)
    }

    @Test
    fun theAgeOfStaleValuesIsInMinutesHoursOrDays() {
        fun status(age: kotlin.time.Duration) = render(QuestWidgetModel.NoData(running, age)).text(R.id.widget_status).text.toString()
        assertEquals("Brak danych, sprzed 15 min", status(15.minutes))
        assertEquals("Brak danych, sprzed 2 d", status(49.hours))
        assertEquals("Brak danych, sprzed chwili", status(kotlin.time.Duration.ZERO))
    }

    @Test
    fun aTapOnTheWholeWidgetStartsTheApplicationOnWyzwaniaAndNothingElse() {
        val context = context()
        val view = render(QuestWidgetModel.Fresh(running))
        val pending = PendingIntents(context).create(PendingIntentSpec.openQuests())
        val saved = shadowOf(pending).savedIntent
        assertEquals("pl.hejtownik.app.internal.OPEN_QUESTS", saved.action)
        assertEquals(MainActivity::class.java.name, saved.component?.className)
        assertNull(saved.extras, "no extra travels with it")
        assertEquals("hejtownik-internal://quests", saved.dataString)
        assertTrue(view.findViewById<View>(R.id.widget_root).hasOnClickListeners())
        for (id in listOf(R.id.widget_title, R.id.widget_count, R.id.widget_status, R.id.widget_bar)) {
            assertTrue(!view.findViewById<View>(id).hasOnClickListeners(), "only the root carries the tap")
        }
        view.findViewById<View>(R.id.widget_root).performClick()
        val started = shadowOf(context as Application).nextStartedActivity
        assertEquals("pl.hejtownik.app.internal.OPEN_QUESTS", started?.action)
        assertEquals(MainActivity::class.java.name, started?.component?.className)
    }

    @Test
    fun everyStateHasAColourSetPictureInLightAndDark() {
        for (dark in listOf(false, true)) {
            night(dark)
            for ((name, model) in states) shot(render(model), "$name-${if (dark) "dark" else "light"}")
        }
        night(false)
        shot(render(QuestWidgetModel.Fresh(running), widthDp = 130), "running-2x1-light")
        night(true)
        shot(render(QuestWidgetModel.Fresh(running), widthDp = 130), "running-2x1-dark")
        night(false)
    }

    @Test
    fun theTitleStaysOnOneLineAtTwoCellsWide() {
        val view = render(QuestWidgetModel.Fresh(running.copy(title = "Rozdaj 30 piorunów postom z Gorących")), widthDp = 130)
        assertEquals(1, view.text(R.id.widget_title).maxLines)
        assertEquals(1, view.text(R.id.widget_status).maxLines)
    }
}
