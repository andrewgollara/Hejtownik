package pl.hejtownik.core.livewatch.hits

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import pl.hejtownik.core.livewatch.source.LiveComment
import pl.hejtownik.core.livewatch.source.LiveItem
import pl.hejtownik.core.livewatch.source.LivePost
import pl.hejtownik.core.livewatch.source.LiveTextScan
import pl.hejtownik.core.livewatch.source.ScanText
import pl.hejtownik.core.watch.ContentKind
import pl.hejtownik.core.watch.WatchContent
import pl.hejtownik.core.watch.WatchIntent
import pl.hejtownik.core.watch.WatchMatch
import pl.hejtownik.core.watch.WatchMatcher
import pl.hejtownik.core.watch.toMatch
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class WatchHitRecord(val key: String, val match: WatchMatch, val scannedAt: Instant, val deleted: Boolean = false) {
    val at: Instant get() = match.createdAt?.let { minOf(it, scannedAt) } ?: scannedAt

    override fun toString(): String = "WatchHitRecord(redacted)"
}

class FalseAlarm(val entryId: String, val at: Instant, val matched: String) {
    override fun toString(): String = "FalseAlarm(redacted)"
}

internal class CheckedBucket(val minute: Long, val count: Int)

class WatchHitsSnapshot internal constructor(
    val hits: List<WatchHitRecord>,
    internal val buckets: List<CheckedBucket>,
    val checkedTotal: Long,
    val alertSerial: Long,
    val falseAlarms: List<FalseAlarm>,
    internal val lastAlertAt: Instant?,
    internal val dismissed: List<String>,
) {
    fun checkedIn(now: Instant, window: Duration = 1.hours): Int {
        val from = (now - window).toEpochMilliseconds() / MINUTE_MS
        return buckets.filter { it.minute >= from }.sumOf { it.count }
    }

    override fun toString(): String = "WatchHitsSnapshot(hits=${hits.size}, checked=$checkedTotal)"

    companion object {
        internal const val MINUTE_MS = 60_000L
        val Empty = WatchHitsSnapshot(emptyList(), emptyList(), 0, 0, emptyList(), null, emptyList())
    }
}

class WatchHits(
    private val clock: Clock,
    private val matcher: () -> WatchMatcher?,
    private val ignored: (author: String?, postSlug: String?, now: Instant) -> Boolean = { _, _, _ -> false },
    private val capacity: Int = DEFAULT_CAPACITY,
    private val maxAge: Duration = DEFAULT_MAX_AGE,
    val alertEvery: Duration = DEFAULT_ALERT_EVERY,
    private val alertFreshFor: Duration = DEFAULT_ALERT_FRESH_FOR,
    private val maxPerAuthor: Int = DEFAULT_MAX_PER_AUTHOR,
) : LiveTextScan {
    private val held = MutableStateFlow(WatchHitsSnapshot.Empty)

    private val closed = MutableStateFlow(false)

    val state: StateFlow<WatchHitsSnapshot> = held.asStateFlow()

    override fun scan(item: LiveItem, text: ScanText) {
        if (closed.value) return
        val compiled = matcher()?.takeIf { !it.isEmpty } ?: return
        val now = clock.now()
        val kind: ContentKind
        val id: String
        val slug: String?
        val author: String
        val at: Instant
        val deleted: Boolean
        when (item) {
            is LivePost -> { kind = ContentKind.Post; id = item.uuid; slug = item.slug; author = item.author; at = minOf(item.at, now); deleted = item.flags.deleted }
            is LiveComment -> { kind = ContentKind.Comment; id = item.uuid; slug = item.postSlug; author = item.author; at = minOf(item.at, now); deleted = item.flags.deleted }
            else -> return
        }
        val match = if (ignored(author, slug, now)) {
            null
        } else {
            compiled.scan(WatchContent(kind, text.title.ifEmpty { null }, text.body), now).toMatch(kind, id, slug, author, at)
        }
        held.update { it.afterChecking(now).let { checked -> if (match == null) checked else checked.withHit(WatchHitRecord(item.key, match, now, deleted), now) } }
    }

    fun dismiss(key: String) {
        val now = clock.now()
        held.update { snapshot ->
            val record = snapshot.hits.firstOrNull { it.key == key } ?: return@update snapshot
            val tokens = record.match.entryIds.mapIndexed { i, entryId -> FalseAlarm(entryId, now, record.match.matched.getOrNull(i).orEmpty()) }
            WatchHitsSnapshot(
                hits = snapshot.hits - record,
                buckets = snapshot.buckets,
                checkedTotal = snapshot.checkedTotal,
                alertSerial = snapshot.alertSerial,
                falseAlarms = (snapshot.falseAlarms + tokens).filter { now - it.at <= FALSE_ALARM_FOR }.takeLast(MAX_FALSE_ALARMS),
                lastAlertAt = snapshot.lastAlertAt,
                dismissed = (snapshot.dismissed + key).takeLast(capacity),
            )
        }
    }

    fun forgetAuthor(username: String) = drop { it.match.authorName.equals(username, ignoreCase = true) }

    fun forgetPost(slug: String) = drop { it.match.postSlug == slug }

    fun forgetEntry(entryId: String) = drop { record -> record.match.entryIds.all { it == entryId } }

    fun clear() {
        held.update { WatchHitsSnapshot.Empty.withSerial(it.alertSerial) }
    }

    fun close() {
        closed.value = true
        clear()
    }

    private fun WatchHitsSnapshot.withSerial(serial: Long) = WatchHitsSnapshot(hits, buckets, checkedTotal, serial, falseAlarms, lastAlertAt, dismissed)

    private fun drop(remove: (WatchHitRecord) -> Boolean) = held.update { snapshot ->
        val kept = snapshot.hits.filterNot(remove)
        if (kept.size == snapshot.hits.size) {
            snapshot
        } else {
            WatchHitsSnapshot(kept, snapshot.buckets, snapshot.checkedTotal, snapshot.alertSerial, snapshot.falseAlarms, snapshot.lastAlertAt, snapshot.dismissed)
        }
    }

    private fun WatchHitsSnapshot.afterChecking(now: Instant): WatchHitsSnapshot {
        val minute = now.toEpochMilliseconds() / WatchHitsSnapshot.MINUTE_MS
        val oldest = minute - BUCKET_MINUTES
        val next = buckets.filter { it.minute >= oldest }.toMutableList()
        val last = next.lastOrNull()
        if (last != null && last.minute == minute) next[next.size - 1] = CheckedBucket(minute, last.count + 1) else next += CheckedBucket(minute, 1)
        return WatchHitsSnapshot(hits, next, checkedTotal + 1, alertSerial, falseAlarms, lastAlertAt, dismissed)
    }

    private fun WatchHitsSnapshot.withHit(record: WatchHitRecord, now: Instant): WatchHitsSnapshot {
        if (record.key in dismissed || hits.any { it.key == record.key }) return this
        val fresh = hits.filter { now - it.scannedAt <= maxAge }
        val index = fresh.indexOfFirst { it.at < record.at }.let { if (it < 0) fresh.size else it }
        val merged = (fresh.subList(0, index) + record + fresh.subList(index, fresh.size)).evicted()
        val worth = record in merged && record.match.intent == WatchIntent.Act && now - record.at <= alertFreshFor &&
            (lastAlertAt == null || now - lastAlertAt >= alertEvery)
        return WatchHitsSnapshot(
            hits = merged,
            buckets = buckets,
            checkedTotal = checkedTotal,
            alertSerial = if (worth) alertSerial + 1 else alertSerial,
            falseAlarms = falseAlarms,
            lastAlertAt = if (worth) now else lastAlertAt,
            dismissed = dismissed,
        )
    }

    private fun List<WatchHitRecord>.evicted(): List<WatchHitRecord> {
        val weakest = compareBy<WatchHitRecord>({ it.match.severity }, { it.at })
        var kept = this
        val authors = kept.groupingBy { it.match.authorName?.lowercase() }.eachCount().filter { it.key != null && it.value > maxPerAuthor }.keys
        for (author in authors) {
            while (kept.count { it.match.authorName?.lowercase() == author } > maxPerAuthor) {
                kept = kept - kept.filter { it.match.authorName?.lowercase() == author }.minWith(weakest)
            }
        }
        while (kept.size > capacity) kept = kept - kept.minWith(weakest)
        return kept
    }

    companion object {
        const val DEFAULT_CAPACITY = 500
        const val DEFAULT_MAX_PER_AUTHOR = 50
        val DEFAULT_MAX_AGE: Duration = 24.hours
        val DEFAULT_ALERT_EVERY: Duration = 30.seconds
        val DEFAULT_ALERT_FRESH_FOR: Duration = 5.minutes
        private const val BUCKET_MINUTES = 61L
        private const val MAX_FALSE_ALARMS = 200
        private val FALSE_ALARM_FOR: Duration = 7.days
    }
}
