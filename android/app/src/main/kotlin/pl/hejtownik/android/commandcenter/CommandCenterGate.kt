package pl.hejtownik.android.commandcenter

import pl.hejtownik.core.model.ModeratorLevel

enum class CommandCenterWidget(val minLevel: ModeratorLevel) {
    Pulse(ModeratorLevel.Moderator1),
    ReportQueue(ModeratorLevel.Moderator1),
    NewContent(ModeratorLevel.Moderator1),
    WatchFeed(ModeratorLevel.Moderator1),
    Trends(ModeratorLevel.Moderator1),
    HotThreads(ModeratorLevel.Moderator1),
    HotSpots(ModeratorLevel.Moderator1),

    StaffActivity(ModeratorLevel.Moderator1),
    ActionLog(ModeratorLevel.Moderator1),
}

object CommandCenterGate {
    val minLevel: ModeratorLevel = ModeratorLevel.Moderator1

    fun allows(level: ModeratorLevel): Boolean = level.hasAtLeast(minLevel)

    fun shows(widgetMinLevel: ModeratorLevel, level: ModeratorLevel): Boolean = allows(level) && level.hasAtLeast(widgetMinLevel)

    fun visibleWidgets(level: ModeratorLevel): Set<CommandCenterWidget> = CommandCenterWidget.entries.filter { shows(it.minLevel, level) }.toSet()
}
