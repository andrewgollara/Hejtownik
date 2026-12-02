import Foundation

public struct FeedPreferences: Equatable, Sendable {
    public static let defaultSorting: FeedSorting = .newest

    public static let defaultPeriod: FeedPeriod = .hours24

    public var sorting: FeedSorting
    public var period: FeedPeriod
    public var tags: [String]
    public var revealed: [String]

    public init(sorting: FeedSorting = FeedPreferences.defaultSorting, period: FeedPeriod = FeedPreferences.defaultPeriod, tags: [String] = [], revealed: [String] = []) {
        self.sorting = sorting
        self.period = period
        self.tags = tags
        self.revealed = revealed
    }
}

public protocol FeedPreferencesStore: AnyObject {
    func load() -> FeedPreferences
    func save(_ preferences: FeedPreferences)
}

public final class UserDefaultsFeedPreferencesStore: FeedPreferencesStore {
    private enum Key {
        static let sorting = "feed_sort"
        static let period = "feed_period"
        static let tags = "feed_tags"
        static let revealed = "feed_revealed"
    }

    private let defaults: UserDefaults

    public init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
    }

    public func load() -> FeedPreferences {
        FeedPreferences(
            sorting: FeedSorting(rawValue: defaults.string(forKey: Key.sorting) ?? "") ?? FeedPreferences.defaultSorting,
            period: FeedPeriod(rawValue: defaults.string(forKey: Key.period) ?? "") ?? FeedPreferences.defaultPeriod,
            tags: defaults.stringArray(forKey: Key.tags) ?? [],
            revealed: defaults.stringArray(forKey: Key.revealed) ?? []
        )
    }

    public func save(_ preferences: FeedPreferences) {
        defaults.set(preferences.sorting.rawValue, forKey: Key.sorting)
        defaults.set(preferences.period.rawValue, forKey: Key.period)
        defaults.set(preferences.tags, forKey: Key.tags)
        defaults.set(preferences.revealed, forKey: Key.revealed)
    }
}

public final class InMemoryFeedPreferencesStore: FeedPreferencesStore {
    public var value: FeedPreferences

    public init(_ value: FeedPreferences = FeedPreferences()) {
        self.value = value
    }

    public func load() -> FeedPreferences { value }

    public func save(_ preferences: FeedPreferences) { value = preferences }
}
