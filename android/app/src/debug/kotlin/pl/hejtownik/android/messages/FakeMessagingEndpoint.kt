package pl.hejtownik.android.messages

import kotlinx.coroutines.runBlocking
import org.koin.core.module.Module
import org.koin.dsl.module
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.Embedded
import pl.hejtownik.core.api.OffsetPage
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.auth.SecretStore
import pl.hejtownik.core.auth.Session
import pl.hejtownik.core.auth.SessionStore
import pl.hejtownik.core.model.Account
import pl.hejtownik.core.model.BlockEntry
import pl.hejtownik.core.model.Conversation
import pl.hejtownik.core.model.ConversationMessage
import pl.hejtownik.core.model.ConversationParticipant
import pl.hejtownik.core.model.ConversationStatus
import pl.hejtownik.core.model.MessagingAccess
import pl.hejtownik.core.model.SentMessage
import pl.hejtownik.core.model.UserProfile
import pl.hejtownik.core.model.UserStats
import pl.hejtownik.core.model.UserSummary
import pl.hejtownik.core.repo.ConversationListStatus
import pl.hejtownik.core.repo.ConversationRepository
import pl.hejtownik.core.repo.NotificationRepository
import pl.hejtownik.core.repo.NotificationScope
import pl.hejtownik.core.repo.UserRepository
import pl.hejtownik.android.messages.MessagingState
import pl.hejtownik.android.messages.MessagingStateStore
import pl.hejtownik.android.settings.LocalSettingsStore
import pl.hejtownik.android.settings.MessageTextMode
import pl.hejtownik.core.model.Notification
import pl.hejtownik.core.model.PostNotification
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import okhttp3.Interceptor
import pl.hejtownik.core.api.createHejtoHttpClient
import java.io.File
import java.io.IOException
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

private const val ME = "kasia_test"

class FakeMessagingEndpoint(private val clock: Clock = Clock.System, private val incomingFlag: File? = null) : ConversationRepository {

    private val threads = linkedMapOf<String, MutableList<ConversationMessage>>()
    private val statuses = mutableMapOf<String, ConversationStatus>()
    private val people = mutableMapOf<String, String>()
    private val unread = mutableSetOf<String>()
    private var counter = 0

    init {
        val now = clock.now()
        conversation("c-anna", "anna_test", ConversationStatus.Active, unread = true) {
            message("anna_test", now - 2.days, "Hej! Widziałaś nowy wpis o **Kotlinie**? [Tu](https://www.hejto.pl/tag/kotlin) jest ciekawa dyskusja.")
            message(ME, now - 2.days + 5.minutes, "Tak, świetny. Dzięki za link!")
            message("anna_test", now - 1.days, "Polecam też https://example.org/artykul, ale to inny serwis, więc apka zapyta, zanim go otworzy.")
            message("anna_test", now - 3.hours, "Jesteś tam? Przy okazji: ![obrazek](https://tracker.example.invalid/pixel.png?id=1) to test: obrazek nie może się sam pobrać.")
            message("anna_test", now - 4.minutes, "Mam jeszcze jedno pytanie, odezwij się, jak znajdziesz chwilę.")
        }
        conversation("c-bartek", "bartek_test", ConversationStatus.Active, unread = false) {
            message(ME, now - 3.days, "Cześć Bartek, przesyłam notatki ze spotkania.")
            message("bartek_test", now - 3.days + 20.minutes, "Dzięki, wielkie! Odezwę się jutro.")
            message("bartek_test", now - 5.hours, "To bardzo długa wiadomość, żeby sprawdzić ucinanie: " + "lorem ipsum dolor sit amet. ".repeat(500))
            message(ME, now - 1.hours, "Dzięki, odezwę się jutro")
        }
        conversation("c-celina", "celina_test", ConversationStatus.Blocked, unread = false) {
            message("celina_test", now - 20.days, "To była ostatnia wiadomość przed blokadą.")
        }
        conversation("c-darek", "darek_test", ConversationStatus.Archived, unread = false) {
            message("darek_test", now - 40.days, "Stara rozmowa, którą zarchiwizowano.")
        }
    }

    val unreadCount: Int get() = unread.size

    private fun conversation(uuid: String, with: String, status: ConversationStatus, unread: Boolean, fill: Builder.() -> Unit) {
        threads[uuid] = mutableListOf()
        statuses[uuid] = status
        people[uuid] = with
        if (unread) this.unread += uuid
        Builder(uuid).fill()
    }

    private inner class Builder(private val uuid: String) {

        fun message(author: String, at: kotlin.time.Instant, content: String) {
            threads.getValue(uuid).add(0, ConversationMessage(uuid = "m-${++counter}", author = UserSummary(author), content = content, excerpt = content.take(80), createdAt = at))
        }
    }

    private fun toConversation(uuid: String): Conversation {
        val last = threads[uuid]?.firstOrNull()
        return Conversation(
            uuid = uuid,
            status = statuses[uuid] ?: ConversationStatus.Active,
            isRead = uuid !in unread,
            participants = listOf(ConversationParticipant(UserSummary(ME)), ConversationParticipant(UserSummary(people.getValue(uuid)))),
            lastMessage = last,
            createdAt = last?.createdAt,
            updatedAt = last?.createdAt,
        )
    }

    private fun sortedUuids(): List<String> = threads.keys.sortedByDescending { threads[it]?.firstOrNull()?.createdAt }

    private fun receiveIncomingIfAsked() {
        val flag = incomingFlag ?: return
        if (!flag.exists()) return
        flag.delete()
        val uuid = "c-bartek"
        val text = "Nowa wiadomość testowa numer ${counter + 1}: sprawdź, czy powiadomienie pokazuje tę treść tylko tam, gdzie powinno."
        threads.getValue(uuid).add(0, ConversationMessage(uuid = "m-${++counter}", author = UserSummary("bartek_test"), content = text, excerpt = text, createdAt = clock.now()))
        statuses[uuid] = ConversationStatus.Active
        unread += uuid
    }

    override suspend fun list(status: ConversationListStatus, query: String?, offset: Int, pageSize: Int): ApiResult<OffsetPage<Conversation>> {
        receiveIncomingIfAsked()
        val wanted = if (status == ConversationListStatus.Archived) ConversationStatus.Archived else null
        val all = sortedUuids()
            .filter { uuid -> if (wanted != null) statuses[uuid] == wanted else statuses[uuid] != ConversationStatus.Archived }
            .filter { uuid -> query == null || people.getValue(uuid).contains(query, ignoreCase = true) }
            .map(::toConversation)
        return ApiResult.Ok(OffsetPage(offset, pageSize, all.size, all.drop(offset).take(pageSize)))
    }

    override suspend fun details(uuid: String, markAsRead: Boolean): ApiResult<Conversation> {
        if (uuid !in threads) return ApiResult.Err(ApiError.NotFound)
        val result = toConversation(uuid)
        if (markAsRead) unread -= uuid
        return ApiResult.Ok(result)
    }

    override suspend fun messages(uuid: String, offset: Int, pageSize: Int): ApiResult<OffsetPage<ConversationMessage>> {
        val all = threads[uuid] ?: return ApiResult.Err(ApiError.NotFound)
        return ApiResult.Ok(OffsetPage(offset, pageSize, all.size, all.drop(offset).take(pageSize)))
    }

    override suspend fun start(username: String): ApiResult<String> {
        val existing = people.entries.firstOrNull { it.value.equals(username, ignoreCase = true) }?.key
        if (existing != null) return ApiResult.Ok(existing)
        val uuid = "c-" + username.replace('_', '-')
        threads[uuid] = mutableListOf()
        statuses[uuid] = ConversationStatus.Active
        people[uuid] = username
        return ApiResult.Ok(uuid)
    }

    override suspend fun send(uuid: String, content: String, attachmentUuids: List<String>): ApiResult<SentMessage> {
        val thread = threads[uuid] ?: return ApiResult.Err(ApiError.NotFound)
        val message = ConversationMessage(uuid = "m-${++counter}", author = UserSummary(ME), content = content.trim(), excerpt = content.trim().take(80), createdAt = clock.now())
        thread.add(0, message)
        return ApiResult.Ok(SentMessage(message.uuid))
    }

    override suspend fun markRead(uuid: String): ApiResult<Unit> {
        unread -= uuid
        return ApiResult.Ok(Unit)
    }

    override suspend fun checkAccess(): ApiResult<MessagingAccess> = ApiResult.Ok(MessagingAccess.Verified)

    override suspend fun archive(uuid: String): ApiResult<Unit> = setStatus(uuid, ConversationStatus.Archived)

    override suspend fun unarchive(uuid: String): ApiResult<Unit> = setStatus(uuid, ConversationStatus.Active)

    private fun setStatus(uuid: String, status: ConversationStatus): ApiResult<Unit> {
        if (uuid !in threads) return ApiResult.Err(ApiError.NotFound)
        statuses[uuid] = status
        return ApiResult.Ok(Unit)
    }

    override suspend fun delete(uuid: String): ApiResult<Unit> {
        threads.remove(uuid)
        statuses.remove(uuid)
        people.remove(uuid)
        unread -= uuid
        return ApiResult.Ok(Unit)
    }

    override suspend fun deleteMessage(conversationUuid: String, messageUuid: String): ApiResult<Unit> {
        threads[conversationUuid]?.removeAll { it.uuid == messageUuid }
        return ApiResult.Ok(Unit)
    }
}

private class FakeUsers(private val endpoint: FakeMessagingEndpoint) : UserRepository {
    private val names = listOf("anna_test", "antek_test", "bartek_test", "celina_test", "darek_test", "ewa_test", ME)

    override suspend fun me(): ApiResult<Account> = ApiResult.Ok(Account(username = ME, numUnreadConversations = endpoint.unreadCount))

    override suspend fun users(sort: pl.hejtownik.core.repo.UserSort, ascending: Boolean, query: String?, page: Int, pageSize: Int): pl.hejtownik.core.api.ApiResult<pl.hejtownik.core.api.Page<pl.hejtownik.core.model.UserProfile>> =
        pl.hejtownik.core.api.ApiResult.Err(pl.hejtownik.core.api.ApiError.NotFound)

    override suspend fun search(query: String, page: Int, pageSize: Int): ApiResult<Page<UserProfile>> {
        val found = if (page == 1) names.filter { it.contains(query, ignoreCase = true) }.map { UserProfile(username = it, description = "Konto testowe.") } else emptyList()
        return ApiResult.Ok(Page(page = page, limit = pageSize, pages = 1, total = found.size, embedded = Embedded(found)))
    }

    override suspend fun user(username: String): ApiResult<UserProfile> = ApiResult.Err(ApiError.NotFound)
    override suspend fun stats(username: String): ApiResult<List<UserStats>> = ApiResult.Err(ApiError.NotFound)
    override suspend fun follow(username: String): ApiResult<Unit> = ApiResult.Ok(Unit)
    override suspend fun unfollow(username: String): ApiResult<Unit> = ApiResult.Ok(Unit)
    override suspend fun block(username: String): ApiResult<Unit> = ApiResult.Ok(Unit)
    override suspend fun unblock(username: String): ApiResult<Unit> = ApiResult.Ok(Unit)
    override suspend fun saveNote(username: String, content: String, hasNote: Boolean): ApiResult<Unit> = ApiResult.Err(ApiError.NotFound)
    override suspend fun deleteNote(username: String): ApiResult<Unit> = ApiResult.Err(ApiError.NotFound)
    override suspend fun blockedUsers(username: String, page: Int, pageSize: Int): ApiResult<Page<BlockEntry>> = ApiResult.Err(ApiError.NotFound)
    override suspend fun warnings(page: Int, pageSize: Int): ApiResult<Page<pl.hejtownik.core.model.UserWarning>> = ApiResult.Err(ApiError.NotFound)
    override suspend fun warning(uuid: String): ApiResult<pl.hejtownik.core.model.UserWarning> = ApiResult.Err(ApiError.NotFound)
    override suspend fun bans(username: String, page: Int, pageSize: Int): ApiResult<Page<pl.hejtownik.core.model.UserBan>> = ApiResult.Err(ApiError.NotFound)
}

private class SeededSecretStore : SecretStore {
    private val values = mutableMapOf<String, String>()

    init {
        runBlocking {
            SessionStore(this@SeededSecretStore).saveSession(
                Session(accessToken = "placeholder-not-a-token", expiresAtEpochMillis = 4_102_444_800_000L, username = ME),
            )
        }
    }

    override suspend fun read(key: String): String? = values[key]
    override suspend fun write(key: String, value: String) { values[key] = value }
    override suspend fun remove(key: String) { values.remove(key) }
}

private class FakeNotifications : NotificationRepository {
    private fun <T> empty(page: Int, limit: Int) = ApiResult.Ok(Page<T>(page = page, limit = limit, pages = 1, total = 0, embedded = Embedded(emptyList())))
    override suspend fun list(page: Int, scope: NotificationScope, pageSize: Int, refreshOn401: Boolean): ApiResult<Page<Notification>> = empty(page, pageSize)
    override suspend fun forPost(slug: String, status: String, page: Int, pageSize: Int): ApiResult<Page<PostNotification>> = empty(page, pageSize)
    override suspend fun markAllRead(): ApiResult<Unit> = ApiResult.Ok(Unit)
    override suspend fun markRead(uuids: List<String>): ApiResult<Int?> = ApiResult.Ok(0)
    override suspend fun markPostRead(slug: String, scopePostOnly: Boolean): ApiResult<Int?> = ApiResult.Ok(0)
}

private class FakeSeeding(files: File, settings: LocalSettingsStore, state: MessagingStateStore) {
    init {
        val file = File(files, "fake-messaging-settings.txt")
        if (file.exists()) {
            val values = file.readLines().mapNotNull { line -> line.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0].trim() to it[1].trim() } }.toMap()
            settings.update { current ->
                current.copy(
                    messaging = current.messaging.copy(
                        messagingEnabledByUser = values["consent"]?.let { it == "1" } ?: current.messaging.messagingEnabledByUser,
                        repliesEnabled = values["replies"]?.let { it == "1" } ?: current.messaging.repliesEnabled,
                        textMode = values["textMode"]?.let(MessageTextMode::fromStored) ?: current.messaging.textMode,
                        bubblesEnabled = values["bubbles"]?.let { it == "1" } ?: current.messaging.bubblesEnabled,
                    ),
                )
            }
            if (values["access"] == "verified") state.update { it.forAccount(ME).copy(access = MessagingAccess.Verified) }

            if (values["bubbleOffered"] == "1") state.update { it.forAccount(ME).withBubbleOffered() }

            if (values["baselined"] == "1") state.update { it.forAccount(ME).copy(baselined = true).withSeen("c-anna", "m-5") }
        }
    }
}

fun fakeMessagingModule(files: File): Module = module {
    val endpoint = FakeMessagingEndpoint(incomingFlag = File(files, "fake-incoming.flag"))
    single<SecretStore> { SeededSecretStore() }
    single<ConversationRepository> { endpoint }
    single<UserRepository> { FakeUsers(endpoint) }
    single<NotificationRepository> { FakeNotifications() }

    single<HttpClient> { createHejtoHttpClient(OkHttp.create { addInterceptor(Interceptor { throw IOException("fake messaging mode: no real network") }) }) }
    single(createdAtStart = true) { FakeSeeding(files, get(), get()) }
}
