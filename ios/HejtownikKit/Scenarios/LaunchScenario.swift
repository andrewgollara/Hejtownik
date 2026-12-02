import Foundation

public enum LaunchScenario: String, CaseIterable, Sendable {

    case login

    case sampleFeed

    case samplePost

    case liveFeed

    case keychainProbe

    public static let launchArgumentKey = "hejtownikScenario"

    public static func parse(_ raw: String?) -> LaunchScenario? {
        guard let raw = raw?.trimmingCharacters(in: .whitespacesAndNewlines), !raw.isEmpty else { return nil }
        return LaunchScenario(rawValue: raw)
    }

    public var usesSampleData: Bool {
        switch self {
        case .sampleFeed, .samplePost: return true
        case .login, .liveFeed, .keychainProbe: return false
        }
    }
}
