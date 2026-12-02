package pl.hejtownik.android.messages.notify

import android.content.Context
import androidx.core.app.Person
import androidx.core.content.LocusIdCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import pl.hejtownik.android.R

class ShortcutAdapter(
    context: Context,
    private val pendingIntents: PendingIntents,
) : ShortcutStore {
    private val appContext = context.applicationContext

    override fun enumerate(): List<ShortcutRef> {
        val pinned = ShortcutManagerCompat.getShortcuts(appContext, ShortcutManagerCompat.FLAG_MATCH_PINNED).map { it.id }.toSet()
        val all = ShortcutManagerCompat.getShortcuts(
            appContext,
            ShortcutManagerCompat.FLAG_MATCH_DYNAMIC or ShortcutManagerCompat.FLAG_MATCH_CACHED or ShortcutManagerCompat.FLAG_MATCH_PINNED,
        )
        return all.map { ShortcutRef(it.id, it.lastChangedTimestamp, pinned = it.id in pinned) }
    }

    override fun push(spec: ShortcutSpec) {
        val person = Person.Builder().setName(spec.personName).setKey(spec.personKey).build()
        val builder = ShortcutInfoCompat.Builder(appContext, spec.id)
            .setShortLabel(spec.label)
            .setIntent(pendingIntents.shortcutIntent(spec.intent))
            .setIcon(IconCompat.createWithResource(appContext, R.drawable.ic_notification))
            .setLocusId(LocusIdCompat(spec.id))
            .setPerson(person)
            .setLongLived(spec.longLived)
        ShortcutManagerCompat.pushDynamicShortcut(appContext, builder.build())
    }

    override fun removeLongLived(ids: List<String>) {
        if (ids.isNotEmpty()) ShortcutManagerCompat.removeLongLivedShortcuts(appContext, ids)
    }

    override fun disable(ids: List<String>) {
        if (ids.isNotEmpty()) ShortcutManagerCompat.disableShortcuts(appContext, ids, appContext.getString(R.string.notify_shortcut_disabled))
    }

    override fun removeAllDynamic() {
        ShortcutManagerCompat.removeAllDynamicShortcuts(appContext)
    }
}
