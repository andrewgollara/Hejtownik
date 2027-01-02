package pl.hejtownik.android.watch

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.hejtownik.core.watch.ContentKind
import pl.hejtownik.core.watch.IgnoredAuthor
import pl.hejtownik.core.watch.WatchIntent
import pl.hejtownik.core.watch.WatchLimits
import pl.hejtownik.core.watch.WatchList
import pl.hejtownik.core.watch.WatchStarterSet
import pl.hejtownik.core.watch.mergeImported
import java.util.UUID
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Instant

enum class WatchPhase { Unavailable, Loading, Unreadable, Ready }

@Immutable
class WatchNotice(val kind: Kind, val a: Int = 0, val b: Int = 0, val c: Int = 0) {
    enum class Kind { Saved, Deleted, StarterAdded, Imported, Replaced, Cleared, NotKept, Full, IgnoreAdded, IgnoreRemoved, ExportFailed, ExportTooLarge }
}

@Immutable
sealed interface WatchScreen {
    data object List : WatchScreen

    class Entry(val session: Int, val draft: EntryDraft, val sample: String, val sampleKind: ContentKind, val saveTried: Boolean) : WatchScreen {
        override fun toString(): String = "Entry(redacted)"
    }

    class Tester(val session: Int, val text: String, val kind: ContentKind) : WatchScreen {
        override fun toString(): String = "Tester(redacted)"
    }

    data object Ignored : WatchScreen

    data object Starter : WatchScreen

    class Import(val session: Int, val text: String, val fromFile: Boolean, val fileRefusal: ImportRefusal?) : WatchScreen {
        override fun toString(): String = "Import(redacted)"
    }
}

@Immutable
class IgnoredRow(val name: String, val until: Instant?) {
    override fun toString(): String = "IgnoredRow(redacted)"
}

@Immutable
class WatchEditorUi(
    val now: Instant,
    val phase: WatchPhase,
    val screen: WatchScreen,
    val filter: WatchFilter,
    val rows: List<WatchRow>,
    val total: Int,
    val actCount: Int,
    val watchCount: Int,
    val ignoredAuthors: List<IgnoredRow>,
    val ignoredPosts: List<IgnoredRow>,
    val saveFailed: Boolean,
    val skipped: Int,
    val notice: WatchNotice?,
    val check: DraftCheck?,
    val sampleResult: TesterResult?,
    val testerResult: TesterResult?,
    val starter: StarterPreview?,
    val import: ImportOutcome?,
    val canExport: Boolean,
) {
    override fun toString(): String = "WatchEditorUi($phase, rows=${rows.size})"

    companion object {
        val Initial = WatchEditorUi(
            Instant.fromEpochSeconds(0), WatchPhase.Loading, WatchScreen.List, WatchFilter.All, emptyList(), 0, 0, 0, emptyList(), emptyList(), false, 0, null, null, null, null, null, null, false,
        )
    }
}

class WatchEditorViewModel(
    private val runtime: WatchRuntime,
    private val clock: Clock = Clock.System,
    private val newId: () -> String = { "w-" + UUID.randomUUID().toString().take(ID_CHARS) },
) : ViewModel() {

    private class Local(val screen: WatchScreen = WatchScreen.List, val filter: WatchFilter = WatchFilter.All, val notice: WatchNotice? = null)

    private val local = MutableStateFlow(Local())
    private var sessions = 0

    init {
        viewModelScope.launch {
            runtime.state.map { it is WatchState.Ready }.distinctUntilChanged().collect { ready -> if (!ready) local.value = Local() }
        }
    }

    val state: StateFlow<WatchEditorUi> = combine(runtime.state, local) { stored, here -> build(stored, here) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, WatchEditorUi.Initial)

    private fun build(stored: WatchState, here: Local): WatchEditorUi {
        val now = clock.now()
        val ready = stored as? WatchState.Ready
        val list = ready?.list ?: WatchList()
        val phase = when (stored) {
            WatchState.Unavailable -> WatchPhase.Unavailable
            WatchState.Loading -> WatchPhase.Loading
            WatchState.Unreadable -> WatchPhase.Unreadable
            is WatchState.Ready -> WatchPhase.Ready
        }
        val screen = here.screen
        val matcher = ready?.matcher
        return WatchEditorUi(
            now = now,
            phase = phase,
            screen = screen,
            filter = here.filter,
            rows = watchRows(list, here.filter, now),
            total = list.entries.size,
            actCount = list.entries.count { it.intent == WatchIntent.Act },
            watchCount = list.entries.count { it.intent == WatchIntent.Watch },
            ignoredAuthors = list.ignoredAuthors.filter { it.isActiveAt(now) }.map { IgnoredRow(it.username, it.until) },
            ignoredPosts = list.ignoredPosts.filter { it.isActiveAt(now) }.map { IgnoredRow(it.slug, it.until) },
            saveFailed = ready?.saveFailed ?: false,
            skipped = ready?.skipped ?: 0,
            notice = here.notice,
            check = (screen as? WatchScreen.Entry)?.let { checkDraft(it.draft, list) },
            sampleResult = (screen as? WatchScreen.Entry)?.let { testDraft(it.draft, it.sample, it.sampleKind, now) },
            testerResult = (screen as? WatchScreen.Tester)?.let { if (matcher == null) null else runTester(matcher, list.entries, it.text, it.kind, now) },
            starter = if (screen == WatchScreen.Starter && ready != null) previewStarter(list) else null,
            import = (screen as? WatchScreen.Import)?.let { page ->
                when {
                    page.fileRefusal != null -> ImportOutcome.Refused(page.fileRefusal)
                    page.text.isEmpty() -> null
                    else -> previewImport(page.text, list)
                }
            },
            canExport = list.entries.isNotEmpty(),
        )
    }

    private fun show(screen: WatchScreen) = local.update { Local(screen, it.filter, null) }

    private fun fresh() = ++sessions

    fun setFilter(filter: WatchFilter) = local.update { Local(it.screen, filter, it.notice) }

    fun dismissNotice() = local.update { Local(it.screen, it.filter, null) }

    fun back(): Boolean {
        if (local.value.screen == WatchScreen.List) return false
        show(WatchScreen.List)
        return true
    }

    private fun notify(notice: WatchNotice, screen: WatchScreen = WatchScreen.List) = local.update { Local(screen, it.filter, notice) }



    fun openNew() = show(WatchScreen.Entry(fresh(), EntryDraft(), "", ContentKind.Comment, saveTried = false))

    fun openEntry(id: String) {
        val entry = (runtime.state.value as? WatchState.Ready)?.list?.entries?.firstOrNull { it.id == id } ?: return
        show(WatchScreen.Entry(fresh(), EntryDraft.of(entry), "", ContentKind.Comment, saveTried = false))
    }

    fun edit(change: (EntryDraft) -> EntryDraft) = local.update {
        val page = it.screen as? WatchScreen.Entry ?: return@update it
        Local(WatchScreen.Entry(page.session, change(page.draft), page.sample, page.sampleKind, page.saveTried), it.filter, it.notice)
    }

    fun snooze(duration: Duration?) = edit { it.copy(snoozeUntil = duration?.let { length -> clock.now() + length }) }

    fun setSample(text: String) = local.update {
        val page = it.screen as? WatchScreen.Entry ?: return@update it
        Local(WatchScreen.Entry(page.session, page.draft, text.take(MAX_SAMPLE_CHARS), page.sampleKind, page.saveTried), it.filter, it.notice)
    }

    fun setSampleKind(kind: ContentKind) = local.update {
        val page = it.screen as? WatchScreen.Entry ?: return@update it
        Local(WatchScreen.Entry(page.session, page.draft, page.sample, kind, page.saveTried), it.filter, it.notice)
    }

    fun save() {
        val page = local.value.screen as? WatchScreen.Entry ?: return
        val list = (runtime.state.value as? WatchState.Ready)?.list ?: return
        val check = checkDraft(page.draft, list)
        if (!check.ok) {
            local.update { Local(WatchScreen.Entry(page.session, page.draft, page.sample, page.sampleKind, saveTried = true), it.filter, it.notice) }
            return
        }
        val entryId = page.draft.id ?: newId()
        val entry = page.draft.toEntry(entryId)
        viewModelScope.launch {
            val result = runtime.update { current ->
                val known = current.entries.any { it.id == entryId }
                current.copy(entries = if (known) current.entries.map { if (it.id == entryId) entry else it } else current.entries + entry)
            }
            finish(result, WatchNotice(WatchNotice.Kind.Saved))
        }
    }

    fun toggleEnabled(id: String) {
        viewModelScope.launch {
            val result = runtime.update { current -> current.copy(entries = current.entries.map { if (it.id == id) it.copy(enabled = !it.enabled) else it }) }
            if (result == WatchUpdate.NotKept) notify(WatchNotice(WatchNotice.Kind.NotKept), local.value.screen)
        }
    }

    fun delete(id: String) {
        viewModelScope.launch {
            val result = runtime.update { current -> current.copy(entries = current.entries.filterNot { it.id == id }) }
            finish(result, WatchNotice(WatchNotice.Kind.Deleted))
        }
    }

    private fun finish(result: WatchUpdate, done: WatchNotice) {
        when (result) {
            WatchUpdate.Saved -> notify(done)
            WatchUpdate.NotKept -> notify(WatchNotice(WatchNotice.Kind.NotKept))
            WatchUpdate.Unavailable -> show(WatchScreen.List)
        }
    }



    fun openTester() = show(WatchScreen.Tester(fresh(), "", ContentKind.Comment))

    fun setTesterText(text: String) = local.update {
        val page = it.screen as? WatchScreen.Tester ?: return@update it
        Local(WatchScreen.Tester(page.session, text.take(MAX_SAMPLE_CHARS), page.kind), it.filter, it.notice)
    }

    fun setTesterKind(kind: ContentKind) = local.update {
        val page = it.screen as? WatchScreen.Tester ?: return@update it
        Local(WatchScreen.Tester(page.session, page.text, kind), it.filter, it.notice)
    }



    fun openIgnored() = show(WatchScreen.Ignored)

    fun ignoreAuthor(rawName: String, duration: Duration?): Boolean {
        val name = rawName.trim().removePrefix("@").trim()
        if (name.isEmpty() || name.length > WatchLimits.MAX_ID || name.any { it.isWhitespace() }) return false
        val until = duration?.let { clock.now() + it }
        viewModelScope.launch {
            val result = runtime.update { it.withIgnoredAuthor(IgnoredAuthor(name, until), clock.now()) }
            if (result == WatchUpdate.Saved) notify(WatchNotice(WatchNotice.Kind.IgnoreAdded), WatchScreen.Ignored)
            else if (result == WatchUpdate.NotKept) notify(WatchNotice(WatchNotice.Kind.NotKept), WatchScreen.Ignored)
        }
        return true
    }

    fun removeIgnoredAuthor(name: String) {
        viewModelScope.launch {
            val result = runtime.update { it.withoutIgnoredAuthor(name) }
            if (result == WatchUpdate.Saved) notify(WatchNotice(WatchNotice.Kind.IgnoreRemoved), WatchScreen.Ignored)
        }
    }

    fun removeIgnoredPost(slug: String) {
        viewModelScope.launch {
            val result = runtime.update { it.withoutIgnoredPost(slug) }
            if (result == WatchUpdate.Saved) notify(WatchNotice(WatchNotice.Kind.IgnoreRemoved), WatchScreen.Ignored)
        }
    }



    fun openStarter() = show(WatchScreen.Starter)

    fun confirmStarter() {
        val starter = WatchStarterSet.entries()
        viewModelScope.launch {
            var added = 0
            var duplicates = 0
            val result = runtime.update { current ->
                val merged = mergeImported(current, starter, newId)
                added = merged.added
                duplicates = merged.duplicates
                merged.list
            }
            finish(result, WatchNotice(WatchNotice.Kind.StarterAdded, added, duplicates))
        }
    }



    fun openImport() = show(WatchScreen.Import(fresh(), "", fromFile = false, fileRefusal = null))

    fun setImportText(text: String) = local.update {
        val page = it.screen as? WatchScreen.Import ?: return@update it
        Local(WatchScreen.Import(page.session, text.take(WatchLimits.MAX_IMPORT_BYTES + 1), fromFile = false, fileRefusal = null), it.filter, it.notice)
    }

    fun importFile(file: WatchFile) = local.update {
        val page = it.screen as? WatchScreen.Import ?: return@update it
        val next = when (file) {
            is WatchFile.Text -> WatchScreen.Import(page.session, file.text, fromFile = true, fileRefusal = null)
            WatchFile.TooBig -> WatchScreen.Import(page.session, "", fromFile = true, fileRefusal = ImportRefusal.TooLarge)
            WatchFile.Unreadable -> WatchScreen.Import(page.session, "", fromFile = true, fileRefusal = ImportRefusal.Unreadable)
        }
        Local(next, it.filter, it.notice)
    }

    fun confirmImport(replace: Boolean) {
        val page = local.value.screen as? WatchScreen.Import ?: return
        val ready = previewImport(page.text, (runtime.state.value as? WatchState.Ready)?.list ?: return) as? ImportOutcome.Ready ?: return
        val entries = ready.preview.entries
        viewModelScope.launch {
            if (replace) {
                val result = runtime.update { it.copy(entries = entries.take(WatchLimits.MAX_ENTRIES)) }
                finish(result, WatchNotice(WatchNotice.Kind.Replaced, entries.size, ready.preview.skipped))
            } else {
                var merged = 0
                val result = runtime.update { current ->
                    val outcome = mergeImported(current, entries, newId)
                    merged = outcome.added
                    outcome.list
                }
                finish(result, WatchNotice(WatchNotice.Kind.Imported, merged, ready.preview.duplicates, ready.preview.skipped))
            }
        }
    }

    private fun export(): WatchExport {
        val list = (runtime.state.value as? WatchState.Ready)?.list ?: return WatchExport.Empty
        return exportOf(list).also { if (it is WatchExport.TooLarge) notify(WatchNotice(WatchNotice.Kind.ExportTooLarge, a = kilobytes(it.bytes)), local.value.screen) }
    }

    fun beginExport(): Boolean = export() is WatchExport.Text

    fun exportText(): String? = (export() as? WatchExport.Text)?.text

    private fun kilobytes(bytes: Int) = (bytes + KILOBYTE - 1) / KILOBYTE

    fun exportFailed() = notify(WatchNotice(WatchNotice.Kind.ExportFailed), local.value.screen)



    fun clearAll() {
        viewModelScope.launch {
            runtime.clear()
            notify(WatchNotice(WatchNotice.Kind.Cleared))
        }
    }

    private companion object {
        const val ID_CHARS = 12
        const val KILOBYTE = 1024
    }
}
