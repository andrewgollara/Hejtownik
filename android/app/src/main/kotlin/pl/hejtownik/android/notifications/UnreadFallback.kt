package pl.hejtownik.android.notifications

fun withBadgeFallback(items: List<NotificationItem>, badge: Int): List<NotificationItem> {
    if (badge <= 0 || items.any { it.unread }) return items
    var left = badge
    return items.map { row -> if (left > 0) row.copy(unread = true).also { left-- } else row }
}
