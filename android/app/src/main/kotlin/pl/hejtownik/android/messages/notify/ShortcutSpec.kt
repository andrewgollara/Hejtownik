package pl.hejtownik.android.messages.notify

class ShortcutSpec(
    val id: String,
    val label: String,
    val personKey: String,
    val personName: String,
    val intent: PendingIntentSpec,
) {
    val longLived: Boolean get() = true

    val categories: List<String> get() = emptyList()

    override fun toString(): String = "ShortcutSpec(id=$id)"
}

data class ShortcutRef(val id: String, val lastChanged: Long, val pinned: Boolean = false)

interface ShortcutStore {

    fun enumerate(): List<ShortcutRef>
    fun push(spec: ShortcutSpec)
    fun removeLongLived(ids: List<String>)

    fun disable(ids: List<String>)
    fun removeAllDynamic()
}

object ShortcutPolicy {
    const val ID_PREFIX = "conv:"

    const val MAX_CONVERSATION_SHORTCUTS = 6

    fun idFor(uuid: String): String? = uuid.takeIf { PendingIntentSpec.CONVERSATION_ID.matches(it) }?.let { ID_PREFIX + it }

    fun uuidOf(id: String): String? = id.takeIf { it.startsWith(ID_PREFIX) }?.removePrefix(ID_PREFIX)?.takeIf { PendingIntentSpec.CONVERSATION_ID.matches(it) }

    fun isOurs(id: String): Boolean = id.startsWith(ID_PREFIX)

    @Suppress("UNUSED_PARAMETER")
    fun build(uuid: String, sender: String, sdk: Int, strings: NotifyStrings): ShortcutSpec? {
        val id = idFor(uuid) ?: return null
        val intent = PendingIntentSpec.shortcut(uuid) ?: return null
        return ShortcutSpec(
            id = id,
            label = strings.shortcutLabel,
            personKey = sender,
            personName = "@$sender",
            intent = intent,
        )
    }

    fun idsToPrune(existing: List<ShortcutRef>, newId: String, cap: Int = MAX_CONVERSATION_SHORTCUTS): List<String> {
        val ours = existing.filter { isOurs(it.id) }
        if (ours.any { it.id == newId }) return emptyList()
        val excess = ours.size - (cap - 1)
        if (excess <= 0) return emptyList()
        return ours.sortedBy { it.lastChanged }.take(excess).map { it.id }
    }

    fun pushWithPrune(store: ShortcutStore, spec: ShortcutSpec, cap: Int = MAX_CONVERSATION_SHORTCUTS) {
        val prune = idsToPrune(store.enumerate(), spec.id, cap)
        if (prune.isNotEmpty()) store.removeLongLived(prune)
        store.push(spec)
    }
}

object ShortcutCleanup {
    fun run(store: ShortcutStore) {
        val ours = store.enumerate().filter { ShortcutPolicy.isOurs(it.id) }
        if (ours.isNotEmpty()) store.removeLongLived(ours.map { it.id })
        val pinned = ours.filter { it.pinned }.map { it.id }
        if (pinned.isNotEmpty()) store.disable(pinned)
        store.removeAllDynamic()
    }
}
