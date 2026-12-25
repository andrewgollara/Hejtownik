package pl.hejtownik.core.automation

import kotlinx.coroutines.CompletableDeferred
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.model.Quest
import pl.hejtownik.core.model.QuestStatus
import pl.hejtownik.core.model.UserQuest
import pl.hejtownik.core.route.RouteBlock
import pl.hejtownik.core.route.RouteMode
import pl.hejtownik.core.route.RoutePolicy
import pl.hejtownik.core.route.RouteProxy
import pl.hejtownik.core.route.RouteState
import pl.hejtownik.core.testing.TestClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.random.Random
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

internal fun runningQuest(
    name: String = "Rozdaj 5 piorunów",
    threshold: Int = 5,
    progress: Int = 0,
    now: Instant,
    uuid: String = "q1",
    status: QuestStatus = QuestStatus.Active,
) = UserQuest(
    uuid = uuid,
    status = status,
    progress = progress,
    createdAt = now - 1.hours,
    expiredAt = now + 20.hours,
    quest = Quest(name = name, description = "", threshold = threshold, scores = threshold),
)

internal class MemoryStore(var state: AutomationState = AutomationState()) : QuestAutomationStore {
    var saves = 0
    override suspend fun load(): AutomationState = state
    override suspend fun save(state: AutomationState) {
        saves++
        this.state = state
    }
}

internal class SwitchableRoute(var ready: Boolean) : RoutePolicy {
    override val mode: RouteMode = RouteMode.Tor
    private val flow = MutableStateFlow<RouteState>(RouteState.Blocked(RouteBlock.Starting(null)))
    override val state: StateFlow<RouteState> get() = flow
    override val epoch: StateFlow<Int> = MutableStateFlow(0)
    override fun check() {
        flow.value = if (ready) RouteState.Ready else RouteState.Blocked(RouteBlock.TunnelDown)
        super.check()
    }
    override fun proxyFor(): RouteProxy = RouteProxy.System
}

internal class FixedRandom(private val bits: Int) : Random() {
    override fun nextBits(bitCount: Int): Int = if (bitCount >= 32) bits else bits ushr (32 - bitCount)
}

internal class FakeAutomationApi(private val clock: TestClock) : QuestAutomationApi {
    val calls = mutableListOf<String>()
    var quests: MutableList<UserQuest> = mutableListOf()
    var posts: MutableList<AutomationPost> = (1..200).map { AutomationPost("p$it", liked = false, commented = false, own = false) }.toMutableList()
    var counts = true
    var questsFailure: ApiResult.Err? = null

    var failQuestsFrom: Int? = null
    var failQuestsWith: ApiResult.Err? = null
    private var questReads = 0
    var postsFailure: ApiResult.Err? = null
    var likeFailure: ApiResult.Err? = null
    var commentFailure: ApiResult.Err? = null
    var startFailure: ApiResult.Err? = null
    var likeGate: CompletableDeferred<Unit>? = null
    var likeThrows: Throwable? = null
    var onPostsRead: (() -> Unit)? = null
    var onLike: (() -> Unit)? = null
    val likeTimes = mutableListOf<Instant>()
    val commentTimes = mutableListOf<Instant>()
    val comments = mutableListOf<Pair<String, String>>()
    val liked = mutableListOf<String>()
    var started = 0

    override suspend fun quests(): ApiResult<List<UserQuest>> {
        calls += "quests"
        questReads++
        questsFailure?.let { return it }
        failQuestsFrom?.let { if (questReads >= it) return checkNotNull(failQuestsWith) }
        return ApiResult.Ok(quests.toList())
    }

    override suspend fun posts(feed: AutomationFeed): ApiResult<List<AutomationPost>> {
        calls += "posts:$feed"
        onPostsRead?.invoke()
        postsFailure?.let { return it }
        return ApiResult.Ok(posts.toList())
    }

    override suspend fun like(slug: String): ApiResult<Unit> {
        calls += "like:$slug"
        likeThrows?.let { throw it }
        likeGate?.await()
        onLike?.invoke()
        likeFailure?.let { return it }
        likeTimes += clock.current
        liked += slug
        posts.replaceAll { if (it.slug == slug) it.copy(liked = true) else it }
        if (counts) bump()
        return ApiResult.Ok(Unit)
    }

    override suspend fun comment(slug: String, text: String): ApiResult<Unit> {
        calls += "comment:$slug"
        commentFailure?.let { return it }
        commentTimes += clock.current
        comments += slug to text
        posts.replaceAll { if (it.slug == slug) it.copy(commented = true) else it }
        if (counts) bump()
        return ApiResult.Ok(Unit)
    }

    override suspend fun startQuest(): ApiResult<Unit> {
        calls += "start"
        startFailure?.let { return it }
        started++
        quests.add(0, runningQuest(now = clock.current, uuid = "q${quests.size + 2}", progress = 0))
        return ApiResult.Ok(Unit)
    }

    private fun bump() {
        val i = quests.indexOfFirst { it.status == QuestStatus.Active }
        if (i < 0) return
        val q = quests[i]
        val progress = q.progress + 1
        quests[i] = q.copy(progress = progress, status = if (progress >= q.threshold) QuestStatus.Completed else QuestStatus.Active)
    }

    fun count(prefix: String) = calls.count { it.startsWith(prefix) }
}

internal fun err(error: ApiError, detail: String? = null) = ApiResult.Err(error, detail)

internal class Harness(
    val clock: TestClock = TestClock(),
    var settings: AutomationSettings = AutomationSettings(enabled = true, piorun = true, start = true, comment = true, comments = listOf("Dobre", "Ciekawe", "Dzięki")),
    val store: MemoryStore = MemoryStore(),
    val route: RoutePolicy = RoutePolicy.Off,
    var account: String? = "tester",
    random: Random = Random(7),
) {
    val api = FakeAutomationApi(clock)
    val engine = QuestAutomationEngine(
        api = api,
        store = store,
        settings = { settings },
        account = { account },
        route = route,
        clock = clock,
        random = random,
    )
    val runner = QuestAutomationRunner(engine, clock)

    val sleeps = mutableListOf<Duration>()
    suspend fun sleep(d: Duration) {
        sleeps += d
        clock.current += d
    }

    suspend fun run(budget: Duration? = null) = runner.run(active = { true }, sleep = ::sleep, budget = budget)
}
