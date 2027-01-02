package pl.hejtownik.core.livewatch.demo

import pl.hejtownik.core.livewatch.source.LiveClip
import pl.hejtownik.core.livewatch.source.LiveComment
import pl.hejtownik.core.livewatch.source.LiveDecision
import pl.hejtownik.core.livewatch.source.LiveFlags
import pl.hejtownik.core.livewatch.source.LivePost
import pl.hejtownik.core.livewatch.source.LiveReport
import pl.hejtownik.core.livewatch.source.ScanText
import kotlin.random.Random
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

internal class DemoPost(val live: LivePost, val scan: ScanText)

internal class DemoComment(val live: LiveComment, val scan: ScanText)

internal class DemoReport(val live: LiveReport, val resolvedAt: Instant?, val rejected: Boolean, val actions: List<String>, val historic: Boolean) {
    fun pendingAt(now: Instant): Boolean = !historic && (live.at ?: Instant.DISTANT_FUTURE) <= now && (resolvedAt == null || resolvedAt > now)

    fun decision(): LiveDecision? =
        resolvedAt?.let {
            LiveDecision(
                uuid = "decision-${live.uuid}",
                at = it,
                rejected = rejected,
                actions = actions,
                reason = live.reason,
                reportedAt = live.at,
                moderator = DemoTexts.moderators[(live.uuid.takeLast(4).toIntOrNull() ?: 0) % DemoTexts.moderators.size],
            )
        }
}

internal class DemoTimeline private constructor(
    val origin: Instant,
    val posts: List<DemoPost>,
    val comments: List<DemoComment>,
    val reports: List<DemoReport>,
) {
    val decisions: List<LiveDecision> = reports.mapNotNull { it.decision() }.sortedBy { it.at }

    fun pendingAt(now: Instant): List<LiveReport> = reports.filter { it.pendingAt(now) }.map { it.live }.sortedByDescending { it.at }

    companion object {
        private const val HISTORY_MIN = -180
        private const val HORIZON_MIN = 60

        fun build(seed: Long, origin: Instant): DemoTimeline {
            val random = Random(seed)
            fun at(minutes: Double): Instant = origin + (minutes * 60_000.0).toLong().milliseconds

            val posts = buildPosts(random, ::at)
            val comments = buildComments(random, ::at, posts)
            return DemoTimeline(origin, posts, comments, buildReports(random, ::at, posts))
        }

        private fun postRate(minute: Int): Double = when {
            minute in 3 until 5 -> 1.6
            minute in 5 until 6 -> 0.7
            minute < 0 -> 0.4
            else -> 0.45
        }

        private fun commentRate(minute: Int): Double = when {
            minute in 3 until 5 -> 7.0
            minute in 5 until 6 -> 3.5
            minute < 0 -> 2.0
            else -> 2.2
        }

        private fun slots(random: Random, rate: (Int) -> Double, bursts: List<Triple<Double, Double, Int>>): List<Double> {
            val out = ArrayList<Double>()
            var carry = 0.0
            for (minute in HISTORY_MIN until HORIZON_MIN) {
                carry += rate(minute)
                val count = carry.toInt()
                carry -= count
                repeat(count) { out += minute + random.nextDouble() }
            }
            for ((from, to, count) in bursts) repeat(count) { out += from + (to - from) * random.nextDouble() }
            return out.sorted()
        }

        private fun buildPosts(random: Random, at: (Double) -> Instant): List<DemoPost> {
            val times = slots(random, ::postRate, listOf(Triple(3.6, 3.9, 12)))
            return times.mapIndexed { index, minute ->
                val flavour = if (index % WATCH_EVERY == WATCH_EVERY - 1) DemoTexts.watchPosts.random(random) else DemoTexts.posts.random(random)
                val title = LiveClip.line(flavour.first, LiveClip.MAX_TITLE)
                val author = DemoTexts.authors.random(random)
                val drawnCommunity = DemoTexts.communities.random(random)
                val drawnTags = DemoTexts.tags.shuffled(random).take(1 + random.nextInt(3))
                val inBurst = minute in BURST_POSTS
                val live = LivePost(
                    uuid = "demo-post-${pad(index + 1)}",
                    slug = "demo-wpis-${index + 1}",
                    at = at(minute),
                    author = author,
                    title = title,
                    excerpt = LiveClip.line(flavour.second, LiveClip.MAX_EXCERPT),
                    community = if (inBurst) DemoTexts.HOT_COMMUNITY else drawnCommunity,
                    tags = if (inBurst) listOf(DemoTexts.HOT_TAG) + drawnTags.filter { it != DemoTexts.HOT_TAG }.take(1) else drawnTags,
                    flags = LiveFlags(controversial = flavour in DemoTexts.watchPosts && random.nextInt(3) == 0),
                )
                DemoPost(live, ScanText(flavour.first, flavour.second))
            }
        }

        private fun buildComments(random: Random, at: (Double) -> Instant, posts: List<DemoPost>): List<DemoComment> {
            val times = slots(random, ::commentRate, listOf(Triple(3.8, 4.2, 40)))
            val titles = posts.associate { it.live.slug to it.live.title }
            var burst = 0
            return times.mapIndexed { index, minute ->
                val body = if (index % WATCH_EVERY == WATCH_EVERY - 2) DemoTexts.watchComments.random(random) else DemoTexts.comments.random(random)
                val drawn = "demo-wpis-${1 + random.nextInt(40)}"
                val author = DemoTexts.authors.random(random)
                val inBurst = minute in BURST_COMMENTS
                val position = if (inBurst) burst++ else -1

                val slug = when {
                    !inBurst -> drawn
                    position % 5 <= 2 -> HOT_THREAD
                    position % 5 == 3 -> WARM_THREAD
                    else -> drawn
                }
                val live = LiveComment(
                    uuid = "demo-comment-${pad(index + 1)}",
                    postSlug = slug,
                    at = at(minute),
                    author = author,
                    postTitle = titles[slug],
                    excerpt = LiveClip.line(body, LiveClip.MAX_EXCERPT),
                    flags = LiveFlags(
                        explicitLanguage = inBurst && slug == HOT_THREAD && position % 7 == 0,
                        pendingReports = if (inBurst && slug == HOT_THREAD && position == 6) 2 else 0,
                    ),
                )
                DemoComment(live, ScanText("", body))
            }
        }

        private val arrivals = listOf(Triple(-75.0, -2.0, 9), Triple(0.0, 3.0, 4), Triple(3.0, 4.5, 24), Triple(4.5, 6.0, 3), Triple(6.0, 12.0, 6), Triple(12.0, 59.0, 20))
        private val resolutions = listOf(Triple(0.0, 3.0, 2), Triple(3.0, 4.5, 2), Triple(4.5, 6.0, 22), Triple(6.0, 12.0, 8), Triple(12.0, 59.0, 20))

        private fun spread(random: Random, from: Double, to: Double, count: Int): List<Double> =
            List(count) { i -> from + (to - from) * (i + 0.1 + 0.8 * random.nextDouble()) / count }

        private fun buildReports(random: Random, at: (Double) -> Instant, posts: List<DemoPost>): List<DemoReport> {
            val created = arrivals.flatMap { (from, to, count) -> spread(random, from, to, count) }.sorted()
            val resolvedTimes = resolutions.flatMap { (from, to, count) -> spread(random, from, to, count) }.sorted()
            val resolvedAt = arrayOfNulls<Double>(created.size)
            val open = ArrayDeque(created.indices.toList())
            for (time in resolvedTimes) {
                val first = open.firstOrNull() ?: break
                if (created[first] <= time) resolvedAt[open.removeFirst()] = time
            }
            val pending = created.mapIndexed { index, minute ->
                DemoReport(
                    live = report(random, at, index, minute, posts),
                    resolvedAt = resolvedAt[index]?.let(at),
                    rejected = random.nextInt(4) == 0,
                    actions = decisionActions(random),
                    historic = false,
                )
            }
            val past = spread(random, -60.0, -1.0, HISTORIC_DECISIONS).mapIndexed { index, decided ->
                val createdMinute = decided - 5.0 - 40.0 * random.nextDouble()
                DemoReport(
                    live = report(random, at, 1000 + index, createdMinute, posts),
                    resolvedAt = at(decided),
                    rejected = random.nextInt(3) == 0,
                    actions = decisionActions(random),
                    historic = true,
                )
            }

            val earlier = spread(random, -22.0 * 60.0, -61.0, EARLIER_DECISIONS).mapIndexed { index, decided ->
                val createdMinute = decided - 10.0 - 120.0 * random.nextDouble()
                DemoReport(
                    live = report(random, at, 2000 + index, createdMinute, posts),
                    resolvedAt = at(decided),
                    rejected = random.nextInt(3) == 0,
                    actions = decisionActions(random),
                    historic = true,
                )
            }
            return pending + past + earlier
        }

        private fun decisionActions(random: Random): List<String> = DemoTexts.actions.random(random)

        private fun report(random: Random, at: (Double) -> Instant, index: Int, minute: Double, posts: List<DemoPost>): LiveReport {
            val onPost = random.nextInt(3) != 0
            val bot = random.nextInt(10) < 7
            val agreement = random.nextInt(10)
            return LiveReport(
                uuid = "demo-report-${pad(index + 1)}",
                at = at(minute),
                targetType = if (onPost) "post" else "post_comment",
                identifier = if (onPost) posts.random(random).live.slug else "demo-comment-${pad(1 + random.nextInt(300))}",
                reason = DemoTexts.reasons.random(random),
                fromAutomoderator = random.nextInt(5) == 0,
                botDecision = if (bot) (if (random.nextBoolean()) "resolve" else "reject") else null,
                botConfidence = if (bot) 52 + random.nextInt(47) else null,
                botAgreed = if (bot) when {
                    agreement < 2 -> true
                    agreement < 3 -> false
                    else -> null
                } else null,
            )
        }

        private fun pad(n: Int): String = n.toString().padStart(4, '0')

        private const val WATCH_EVERY = 9
        private const val HISTORIC_DECISIONS = 14
        private const val EARLIER_DECISIONS = 46

        private val BURST_POSTS = 3.6..3.9
        private val BURST_COMMENTS = 3.8..4.2
        const val HOT_THREAD = "demo-wpis-12"
        const val WARM_THREAD = "demo-wpis-31"
    }
}
