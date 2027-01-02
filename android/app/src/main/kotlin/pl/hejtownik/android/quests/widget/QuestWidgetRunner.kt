package pl.hejtownik.android.quests.widget

import pl.hejtownik.android.messages.PollSession
import pl.hejtownik.android.messages.QuietHours
import pl.hejtownik.android.settings.QuietHoursSetting
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.repo.QuestReader
import pl.hejtownik.core.route.RouteBlockedException
import pl.hejtownik.core.route.RoutePolicy
import java.time.ZoneId
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

interface QuestWidgetHost {
    fun placed(): Boolean

    suspend fun refresh()
}

enum class QuestWidgetRun { NoWidget, SignedOut, AccountChanged, RouteBlocked, Paused, Capped, AppOpen, Quiet, Off, Read, Failed }

class QuestWidgetRunner(
    private val session: PollSession,
    private val quests: QuestReader,
    private val store: QuestWidgetStore,
    private val host: QuestWidgetHost,
    private val questsOff: () -> Boolean,
    private val quietHours: () -> QuietHoursSetting,
    private val isForeground: () -> Boolean,
    private val clock: Clock = Clock.System,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
    private val route: RoutePolicy = RoutePolicy.Off,
) {
    suspend fun run(): QuestWidgetRun {
        if (!host.placed()) return QuestWidgetRun.NoWidget
        try {
            route.check()
        } catch (_: RouteBlockedException) {
            return QuestWidgetRun.RouteBlocked
        }
        val user = session.loggedInUser()
        if (user == null) {
            store.clearSnapshot()
            host.refresh()
            return QuestWidgetRun.SignedOut
        }
        val now = clock.now()
        val today = java.time.Instant.ofEpochMilli(now.toEpochMilliseconds()).atZone(zone()).toLocalDate().toString()
        var counters = store.counters().let { if (it.day == today) it else it.copy(day = today, requestsToday = 0) }

        if (counters.notBefore?.let { it > now } == true) {
            store.writeCounters(counters)
            return QuestWidgetRun.Paused
        }
        if (counters.requestsToday >= MAX_REQUESTS_PER_DAY) {
            store.writeCounters(counters)
            return QuestWidgetRun.Capped
        }
        if (isForeground()) return QuestWidgetRun.AppOpen
        if (QuietHours.isQuiet(quietHours(), now, zone())) return QuestWidgetRun.Quiet
        if (questsOff()) {
            store.writeSnapshot(QuestWidgetSnapshot.of(emptyList(), user, questsOff = true, now = now))
            host.refresh()
            return QuestWidgetRun.Off
        }

        counters = counters.copy(requestsToday = counters.requestsToday + 1, notBefore = null)
        store.writeCounters(counters)
        val result = quests.list(page = 1, pageSize = 20, refreshOn401 = false)
        if (session.loggedInUser() != user) {
            store.clearSnapshot()
            host.refresh()
            return QuestWidgetRun.AccountChanged
        }
        return when (result) {
            is ApiResult.Ok -> {
                store.writeSnapshot(QuestWidgetSnapshot.of(result.value.items, user, questsOff = false, now = now))
                host.refresh()
                QuestWidgetRun.Read
            }
            is ApiResult.Err -> {
                val error = result.error
                val paused = error is ApiError.RateLimited
                if (error is ApiError.RateLimited) {
                    val wait = (error.retryAfter ?: DEFAULT_RATE_LIMIT_WAIT).coerceIn(MIN_RATE_LIMIT_WAIT, MAX_RATE_LIMIT_WAIT)
                    store.writeCounters(counters.copy(notBefore = now + wait))
                }
                store.markFailed()
                host.refresh()
                if (paused) QuestWidgetRun.Paused else QuestWidgetRun.Failed
            }
        }
    }

    companion object {
        const val MAX_REQUESTS_PER_DAY = 6
        val DEFAULT_RATE_LIMIT_WAIT: Duration = 15.minutes
        val MIN_RATE_LIMIT_WAIT: Duration = 1.minutes
        val MAX_RATE_LIMIT_WAIT: Duration = 6.hours
    }
}
