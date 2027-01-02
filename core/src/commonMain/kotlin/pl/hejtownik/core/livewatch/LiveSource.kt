package pl.hejtownik.core.livewatch

enum class SourceKind { Pulse, Stream, Counter }

enum class LiveSource(
    val kind: SourceKind,
    val requestCost: Int = 1,
    val isBase: Boolean = false,
    val skippedInShadow: Boolean = false,
) {
    Reports(SourceKind.Pulse, isBase = true),
    Posts(SourceKind.Stream, skippedInShadow = true),
    Comments(SourceKind.Stream, skippedInShadow = true),
    ReportsBot(SourceKind.Stream),
    Decisions(SourceKind.Stream, requestCost = 2, skippedInShadow = true),
    Posts24h(SourceKind.Counter),
    UsersTotal(SourceKind.Counter),
}
