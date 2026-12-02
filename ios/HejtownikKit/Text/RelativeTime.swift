import Foundation

public enum RelativeTime {
    public static func label(createdAt: Date, now: Date, calendar: Calendar) -> String {
        let age = now.timeIntervalSince(createdAt)
        if age < 60 { return "teraz" }
        if age < 3_600 { return "\(Int(age / 60)) min temu" }
        if age < 86_400 { return "\(Int(age / 3_600)) godz. temu" }
        let createdDay = calendar.startOfDay(for: createdAt)
        let today = calendar.startOfDay(for: now)
        let days = calendar.dateComponents([.day], from: createdDay, to: today).day ?? 0
        switch days {

        case ..<1: return "\(Int(age / 3_600)) godz. temu"
        case 1: return "wczoraj"
        case 2..<7: return "\(days) dni temu"
        default: return dateLabel(createdAt, calendar: calendar)
        }
    }

    public static func dateLabel(_ date: Date, calendar: Calendar) -> String {
        let components = calendar.dateComponents([.day, .month, .year], from: date)
        return twoDigits(components.day ?? 0) + "." + twoDigits(components.month ?? 0) + "." + String(components.year ?? 0)
    }

    private static func twoDigits(_ value: Int) -> String {
        value < 10 ? "0\(value)" : String(value)
    }
}

public extension Calendar {

    static var hejto: Calendar {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone.current
        return calendar
    }
}
