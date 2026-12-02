import Foundation
import Testing
@testable import HejtownikKit

struct RelativeTimeTests {
    let warsaw: Calendar = {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: "Europe/Warsaw")!
        return calendar
    }()

    let utc: Calendar = {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: "UTC")!
        return calendar
    }()

    let now = RelativeTimeTests.date("2026-10-04T12:00:00+02:00")

    static func date(_ iso: String) -> Date {
        ISO8601DateFormatter().date(from: iso)!
    }

    func label(_ created: String, now nowAt: Date? = nil, calendar: Calendar? = nil) -> String {
        RelativeTime.label(createdAt: Self.date(created), now: nowAt ?? now, calendar: calendar ?? warsaw)
    }

    @Test func underAMinuteIsJustNow() {
        #expect(label("2026-10-04T12:00:00+02:00") == "teraz")
        #expect(label("2026-10-04T11:59:01+02:00") == "teraz")
    }

    @Test func aTimestampInTheFutureIsJustNowNotANegativeAge() {
        #expect(label("2026-10-04T12:03:00+02:00") == "teraz")
        #expect(label("2026-10-05T12:00:00+02:00") == "teraz")
    }

    @Test func minutesDoNotInflect() {
        #expect(label("2026-10-04T11:59:00+02:00") == "1 min temu")
        #expect(label("2026-10-04T11:58:00+02:00") == "2 min temu")
        #expect(label("2026-10-04T11:55:00+02:00") == "5 min temu")
        #expect(label("2026-10-04T11:38:00+02:00") == "22 min temu")
        #expect(label("2026-10-04T11:00:01+02:00") == "59 min temu")
    }

    @Test func hoursStartAtSixtyMinutesAndRunToTwentyFour() {
        #expect(label("2026-10-04T11:00:00+02:00") == "1 godz. temu")
        #expect(label("2026-10-04T10:00:00+02:00") == "2 godz. temu")
        #expect(label("2026-10-04T01:00:00+02:00") == "11 godz. temu")
        #expect(label("2026-10-03T14:00:00+02:00") == "22 godz. temu")
        #expect(label("2026-10-03T12:00:01+02:00") == "23 godz. temu")
    }

    @Test func lessThanADayAgoIsHoursEvenAcrossMidnight() {
        #expect(label("2026-10-03T23:30:00+02:00", now: Self.date("2026-10-04T01:00:00+02:00")) == "1 godz. temu")
    }

    @Test func theCalendarDayBeforeIsYesterdayOnceADayHasPassed() {
        #expect(label("2026-10-03T12:00:00+02:00") == "wczoraj")
        #expect(label("2026-10-03T08:00:00+02:00") == "wczoraj")
        #expect(label("2026-10-03T00:00:00+02:00") == "wczoraj")
    }

    @Test func twoToSixDaysAreCountedInCalendarDays() {
        #expect(label("2026-10-02T23:00:00+02:00") == "2 dni temu")
        #expect(label("2026-10-02T12:00:00+02:00") == "2 dni temu")
        #expect(label("2026-09-29T12:00:00+02:00") == "5 dni temu")
        #expect(label("2026-09-28T01:00:00+02:00") == "6 dni temu")
    }

    @Test func aWeekOrMoreIsADateWithLatinDigits() {
        #expect(label("2026-09-27T12:00:00+02:00") == "27.09.2026")
        #expect(label("2025-01-05T08:30:00+01:00") == "05.01.2025")
        #expect(label("2019-12-31T23:59:59+01:00") == "31.12.2019")
    }

    @Test func theDayBoundaryFollowsTheCalendarItIsAskedFor() {

        let nowAt = Self.date("2026-10-04T22:30:00Z")
        #expect(label("2026-10-03T21:00:00Z", now: nowAt, calendar: warsaw) == "2 dni temu")
        #expect(label("2026-10-03T21:00:00Z", now: nowAt, calendar: utc) == "wczoraj")
    }

    @Test func anotherOffsetIsComparedByTheInstant() {
        #expect(label("2026-10-04T10:00:00-04:00") == "teraz")
        #expect(label("2026-10-04T03:00:00-04:00") == "3 godz. temu")
    }
}
