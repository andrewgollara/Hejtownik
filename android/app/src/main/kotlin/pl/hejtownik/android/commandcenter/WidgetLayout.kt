package pl.hejtownik.android.commandcenter

import androidx.compose.runtime.Immutable

val CommandCenterWidget.arrangeable: Boolean get() = this != CommandCenterWidget.ActionLog

@Immutable
data class WidgetLayout(val order: List<CommandCenterWidget> = Default, val hidden: Set<CommandCenterWidget> = emptySet()) {

    fun shown(allowed: Set<CommandCenterWidget>): List<CommandCenterWidget> = order.filter { it in allowed && it !in hidden }

    fun isHidden(widget: CommandCenterWidget): Boolean = widget in hidden

    fun toggle(widget: CommandCenterWidget): WidgetLayout =
        if (!widget.arrangeable) this else copy(hidden = if (widget in hidden) hidden - widget else hidden + widget)

    fun moveUp(widget: CommandCenterWidget): WidgetLayout = move(widget, -1)

    fun moveDown(widget: CommandCenterWidget): WidgetLayout = move(widget, 1)

    private fun move(widget: CommandCenterWidget, by: Int): WidgetLayout {
        val at = order.indexOf(widget)
        val to = at + by
        if (at < 0 || to !in order.indices) return this
        val next = order.toMutableList()
        next[at] = next[to].also { next[to] = next[at] }
        return copy(order = next)
    }

    fun encodedOrder(): List<String> = if (order == Default) emptyList() else order.map { it.name }

    fun encodedHidden(): Set<String> = hidden.mapTo(sortedSetOf()) { it.name }

    companion object {
        val Default: List<CommandCenterWidget> = listOf(
            CommandCenterWidget.Pulse,
            CommandCenterWidget.ReportQueue,
            CommandCenterWidget.WatchFeed,
            CommandCenterWidget.HotThreads,
            CommandCenterWidget.NewContent,
            CommandCenterWidget.StaffActivity,
            CommandCenterWidget.HotSpots,
            CommandCenterWidget.Trends,
        )

        fun of(storedOrder: List<String>, storedHidden: Set<String>): WidgetLayout {
            val byName = Default.associateBy { it.name }
            val chosen = storedOrder.mapNotNull { byName[it] }.distinct()
            val order = chosen + Default.filter { it !in chosen }
            return WidgetLayout(order, storedHidden.mapNotNull { byName[it] }.toSet())
        }
    }
}
