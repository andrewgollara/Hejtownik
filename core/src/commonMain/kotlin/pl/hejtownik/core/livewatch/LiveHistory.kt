package pl.hejtownik.core.livewatch

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

enum class HistoryKind { Gauge, Count }

enum class HistoryMetric(val id: String, val kind: HistoryKind, val labelled: Boolean = false) {
    PendingReports("pending_reports", HistoryKind.Gauge),
    BotPending("bot_pending", HistoryKind.Gauge),
    Posts("posts", HistoryKind.Count),
    Comments("comments", HistoryKind.Count),
    WatchHits("watch_hits", HistoryKind.Count),
    Decisions("decisions", HistoryKind.Count),
    CommunityPosts("community_posts", HistoryKind.Count, labelled = true),
    TagPosts("tag_posts", HistoryKind.Count, labelled = true);

    companion object {
        fun byId(id: String): HistoryMetric? = entries.firstOrNull { it.id == id }
    }
}

@Serializable
data class HistoryCell(val metric: String, val label: String? = null, val bucket: Long, val value: Int, val observed: Int? = null)

@Serializable
data class HistorySnapshot(
    val fine: List<HistoryCell> = emptyList(),
    val hourly: List<HistoryCell> = emptyList(),
    val since: Long? = null,
    val version: Int = VERSION,
    val coarse: List<HistoryCell> = emptyList(),
) {
    fun withoutLabels(): HistorySnapshot = copy(
        fine = fine.filter { it.label == null },
        hourly = hourly.filter { it.label == null },
        coarse = coarse.filter { it.label == null },
    )

    companion object {
        const val VERSION = 2
    }
}

object LiveHistoryCodec {
    private val json = Json { ignoreUnknownKeys = true }

    fun encode(snapshot: HistorySnapshot): String = json.encodeToString(HistorySnapshot.serializer(), snapshot)

    fun decode(text: String): HistorySnapshot? {
        val root = try {
            json.parseToJsonElement(text) as? JsonObject
        } catch (_: Exception) {
            null
        } ?: return null
        fun cells(name: String): List<HistoryCell> = (root[name] as? JsonArray).orEmpty().mapNotNull { element ->
            try {
                json.decodeFromJsonElement(HistoryCell.serializer(), element)
            } catch (_: Exception) {
                null
            }
        }
        val since = (root["since"] as? JsonPrimitive)?.longOrNull
        val version = (root["version"] as? JsonPrimitive)?.intOrNull ?: HistorySnapshot.VERSION
        return HistorySnapshot(cells("fine"), cells("hourly"), since, version, cells("coarse"))
    }
}

data class HistoryPoint(val start: Instant, val value: Int?)

enum class HistoryResolution(val bucket: Duration, val keep: Duration) {
    Fine(LiveHistory.FINE_MS.milliseconds, LiveHistory.FINE_KEEP),
    Hourly(LiveHistory.HOUR_MS.milliseconds, LiveHistory.HOURLY_KEEP),
    Coarse(LiveHistory.COARSE_MS.milliseconds, LiveHistory.COARSE_KEEP),
}

data class HistorySpan(val start: Instant, val length: Duration, val value: Int?, val observed: Duration)

interface LiveHistoryStore {
    suspend fun load(): HistorySnapshot?
    suspend fun save(snapshot: HistorySnapshot)
    suspend fun clear()
}

class LiveHistory(private val clock: Clock) {
    private data class Key(val metric: HistoryMetric, val label: String?)

    private class Cell(var value: Int, var slots: Int, val seq: Long)

    private class Ring(val ms: Long, val keep: Duration) {
        val cells = HashMap<Key, HashMap<Long, Cell>>()

        val labelsAt = HashMap<Pair<HistoryMetric, Long>, HashSet<String>>()
    }

    private val fine = Ring(FINE_MS, FINE_KEEP)
    private val hourly = Ring(HOUR_MS, HOURLY_KEEP)
    private val coarse = Ring(COARSE_MS, COARSE_KEEP)
    private val rings = listOf(fine, hourly, coarse)
    private var latest: Instant? = null
    private var since: Long? = null
    private var writes = 0L

    val firstSampleAt: Instant? get() = since?.let { Instant.fromEpochMilliseconds(it) }

    var revision: Long = 0
        private set

    fun cellCount(): Int = rings.sumOf { ring -> ring.cells.values.sumOf { it.size } }

    fun isEmpty(): Boolean = cellCount() == 0

    fun record(metric: HistoryMetric, value: Int, label: String? = null, at: Instant = clock.now()) {
        val sampleAt = minOf(at, clock.now() + LiveCadence.CLOCK_SLACK_MINUTES.minutes)
        require(metric.labelled == (label != null)) { "label given exactly for labelled metrics" }
        if (label != null && !isUsableLabel(label)) return
        val newest = latest?.let { maxOf(it, sampleAt) } ?: sampleAt
        if (sampleAt < newest - COARSE_KEEP) return
        latest = newest
        revision++
        if (since == null) since = sampleAt.toEpochMilliseconds()
        val key = Key(metric, label)
        val sample = value.coerceIn(0, MAX_CELL)
        val ms = sampleAt.toEpochMilliseconds()
        val inFine = sampleAt >= newest - FINE_KEEP
        val newSlot = inFine && fine.cells[key]?.containsKey(ms / FINE_MS) != true
        if (metric.labelled) {

            if (sampleAt >= newest - LABEL_KEEP) put(fine, key, ms / FINE_MS, sample, newSlot)
        } else {
            if (inFine) put(fine, key, ms / FINE_MS, sample, newSlot)
            if (sampleAt >= newest - HOURLY_KEEP) put(hourly, key, ms / HOUR_MS, sample, newSlot)
            put(coarse, key, ms / COARSE_MS, sample, newSlot)
        }
        prune(newest)
    }

    fun raise(metric: HistoryMetric, value: Int, at: Instant, label: String? = null) {
        require(metric.kind == HistoryKind.Count) { "only a count can be raised" }
        val existing = fine.cells[Key(metric, label)]?.get(at.toEpochMilliseconds() / FINE_MS)?.value
        record(metric, if (existing == null) value else (value - existing).coerceAtLeast(0), label, at = at)
    }

    fun labels(metric: HistoryMetric, from: Instant, to: Instant): Set<String> {
        require(metric.labelled) { "only a labelled metric has labels" }
        val first = from.toEpochMilliseconds().floorDiv(FINE_MS)
        val last = (to.toEpochMilliseconds() - 1).floorDiv(FINE_MS)
        val found = HashSet<String>()
        for (bucket in first..last) fine.labelsAt[metric to bucket]?.let { found += it }
        return found
    }

    fun series(metric: HistoryMetric, label: String? = null, window: Duration = 3.hours, now: Instant = clock.now()): List<HistoryPoint> {
        val useFine = window <= FINE_KEEP
        val ring = if (useFine) fine else hourly
        val cells = ring.cells[Key(metric, label)].orEmpty()
        val last = now.toEpochMilliseconds() / ring.ms
        val first = (now - window).toEpochMilliseconds() / ring.ms + 1
        return (first..last).map { bucket -> HistoryPoint(Instant.fromEpochMilliseconds(bucket * ring.ms), cells[bucket]?.value) }
    }

    fun spans(metric: HistoryMetric, resolution: HistoryResolution, from: Instant, to: Instant, label: String? = null): List<HistorySpan> {
        val ring = when (resolution) {
            HistoryResolution.Fine -> fine
            HistoryResolution.Hourly -> hourly
            HistoryResolution.Coarse -> coarse
        }
        val cells = ring.cells[Key(metric, label)].orEmpty()
        val first = from.toEpochMilliseconds().floorDiv(ring.ms)
        val last = (to.toEpochMilliseconds() - 1).floorDiv(ring.ms)
        val length = ring.ms.milliseconds
        return (first..last).map { bucket ->
            val cell = cells[bucket]
            val observed = when {
                cell == null -> Duration.ZERO
                ring === fine -> length
                else -> minOf(length, FINE_MS.milliseconds * cell.slots.coerceAtLeast(1))
            }
            HistorySpan(Instant.fromEpochMilliseconds(bucket * ring.ms), length, cell?.value, observed)
        }
    }

    fun snapshot(): HistorySnapshot = HistorySnapshot(fine.toCells(), hourly.toCells(), since, coarse = coarse.toCells())

    fun restore(snapshot: HistorySnapshot) {
        clear()
        since = snapshot.since
        latest = clock.now()
        val now = clock.now()
        snapshot.fine.forEach { restoreCell(fine, it, now) }
        snapshot.hourly.forEach { restoreCell(hourly, it, now) }
        snapshot.coarse.forEach { restoreCell(coarse, it, now) }
        prune(now)
    }

    fun clear() {
        rings.forEach {
            it.cells.clear()
            it.labelsAt.clear()
        }
        latest = null
        since = null
        revision++
    }

    suspend fun load(store: LiveHistoryStore) {
        store.load()?.let { restore(it) }
    }

    suspend fun save(store: LiveHistoryStore) = store.save(snapshot())

    suspend fun wipe(store: LiveHistoryStore) {
        clear()
        store.clear()
    }

    private fun restoreCell(ring: Ring, cell: HistoryCell, now: Instant) {
        val metric = HistoryMetric.byId(cell.metric) ?: return
        if (metric.labelled != (cell.label != null) || cell.value < 0) return
        val limit = (now + LiveCadence.CLOCK_SLACK_MINUTES.minutes).toEpochMilliseconds().floorDiv(ring.ms)
        if (cell.bucket > limit) return
        val value = cell.value.coerceAtMost(MAX_CELL)
        if (metric.labelled) {
            if (ring !== fine || cell.label == null || !isUsableLabel(cell.label)) return
            put(ring, Key(metric, cell.label), cell.bucket, value, newSlot = false)
            return
        }
        val slots = if (ring === fine) 1 else (cell.observed ?: 0).coerceIn(0, ring.ms.toInt() / FINE_MS.toInt())
        ring.cells.getOrPut(Key(metric, null)) { HashMap() }[cell.bucket] = Cell(value, slots, ++writes)
    }

    private fun put(ring: Ring, key: Key, bucket: Long, value: Int, newSlot: Boolean) {
        val cells = ring.cells.getOrPut(key) { HashMap() }
        val old = cells[bucket]
        if (old == null) {


            val inherited = if (key.metric.labelled) makeRoom(ring, key.metric, bucket) else 0
            cells[bucket] = Cell((value.toLong() + inherited).coerceAtMost(MAX_CELL.toLong()).toInt(), if (newSlot) 1 else 0, ++writes)
            if (key.metric.labelled) ring.labelsAt.getOrPut(key.metric to bucket) { HashSet() }.add(key.label!!)
        } else {
            old.value = if (key.metric.kind == HistoryKind.Count) (old.value.toLong() + value).coerceAtMost(MAX_CELL.toLong()).toInt() else value
            if (newSlot && ring !== fine) old.slots++
        }
    }

    private fun makeRoom(ring: Ring, metric: HistoryMetric, bucket: Long): Int {
        val labels = ring.labelsAt[metric to bucket] ?: return 0
        if (labels.size < CANDIDATES) return 0
        val victim = labels.minWith(
            compareBy<String> { ring.cells.getValue(Key(metric, it)).getValue(bucket).value }
                .thenBy { ring.cells.getValue(Key(metric, it)).getValue(bucket).seq },
        )
        val cells = ring.cells.getValue(Key(metric, victim))
        val inherited = cells.getValue(bucket).value
        cells.remove(bucket)
        labels.remove(victim)
        if (cells.isEmpty()) ring.cells.remove(Key(metric, victim))
        return inherited
    }

    private fun prune(newest: Instant) {
        for (ring in rings) {
            val floor = (newest - ring.keep).toEpochMilliseconds() / ring.ms
            val labelFloor = (newest - LABEL_KEEP).toEpochMilliseconds() / ring.ms
            val iterator = ring.cells.entries.iterator()
            while (iterator.hasNext()) {
                val (key, cells) = iterator.next()
                val lowest = if (key.metric.labelled) maxOf(floor, labelFloor) else floor
                cells.keys.removeAll { it < lowest }
                if (cells.isEmpty()) iterator.remove()
            }
            ring.labelsAt.keys.removeAll { (_, bucket) -> bucket < labelFloor }
        }
    }

    private fun Ring.toCells(): List<HistoryCell> {
        val kept = HashSet<Pair<Key, Long>>()

        for ((place, labels) in labelsAt) {
            val (metric, bucket) = place
            labels.sortedWith(compareByDescending<String> { cells.getValue(Key(metric, it)).getValue(bucket).value }.thenBy { cells.getValue(Key(metric, it)).getValue(bucket).seq })
                .take(TOP_LABELS).forEach { kept += Key(metric, it) to bucket }
        }
        return cells.entries.flatMap { (key, buckets) ->
            buckets.filter { (bucket, _) -> !key.metric.labelled || (key to bucket) in kept }
                .map { (bucket, cell) -> HistoryCell(key.metric.id, key.label, bucket, cell.value, if (this === fine) null else cell.slots) }
        }.sortedWith(compareBy({ it.metric }, { it.label }, { it.bucket }))
    }

    companion object {
        val FINE_KEEP: Duration = 48.hours
        val HOURLY_KEEP: Duration = 14.days
        val COARSE_KEEP: Duration = 60.days
        const val FINE_MS: Long = 5L * 60 * 1000
        const val HOUR_MS: Long = 60L * 60 * 1000
        const val COARSE_MS: Long = 6L * 60 * 60 * 1000
        const val TOP_LABELS = 30

        const val CANDIDATES = 200

        val LABEL_KEEP: Duration = 12.hours

        const val MAX_LABEL = 63

        const val MAX_CELL = 1_000_000

        fun isUsableLabel(label: String): Boolean = label.isNotBlank() && label.length <= MAX_LABEL && label.none { it.isISOControl() || it.isBidiControl() }

        internal fun Char.isBidiControl(): Boolean = code in 0x202A..0x202E || code in 0x2066..0x2069 || code == 0x200E || code == 0x200F || code == 0x061C
    }
}
