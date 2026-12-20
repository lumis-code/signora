import Foundation

/// Календарный день (как java.time.LocalDate): год, месяц, день без времени.
/// Хранится как число дней от 1970-01-01, поэтому сравнение и «+1 день» простые.
public struct LocalDate: Hashable, Comparable, Sendable, CustomStringConvertible {
    public let epochDay: Int

    public init(epochDay: Int) { self.epochDay = epochDay }

    public init(year: Int, month: Int, day: Int) {
        // Алгоритм «days from civil» (Howard Hinnant), как в java.time.
        let y = month <= 2 ? year - 1 : year
        let era = (y >= 0 ? y : y - 399) / 400
        let yoe = y - era * 400
        let mp = (month + 9) % 12
        let doy = (153 * mp + 2) / 5 + day - 1
        let doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        epochDay = era * 146097 + doe - 719468
    }

    public var components: (year: Int, month: Int, day: Int) {
        let z = epochDay + 719468
        let era = (z >= 0 ? z : z - 146096) / 146097
        let doe = z - era * 146097
        let yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365
        let doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
        let mp = (5 * doy + 2) / 153
        let d = doy - (153 * mp + 2) / 5 + 1
        let m = mp < 10 ? mp + 3 : mp - 9
        return (yoe + era * 400 + (m <= 2 ? 1 : 0), m, d)
    }

    public func plusDays(_ n: Int) -> LocalDate { LocalDate(epochDay: epochDay + n) }
    public func minusDays(_ n: Int) -> LocalDate { LocalDate(epochDay: epochDay - n) }

    /// Формат yyyy-MM-dd (как LocalDate.toString()).
    public var description: String {
        let c = components
        return String(format: "%04d-%02d-%02d", c.year, c.month, c.day)
    }

    public static func parse(_ s: String) -> LocalDate? {
        let p = s.split(separator: "-").compactMap { Int($0) }
        guard p.count == 3 else { return nil }
        return LocalDate(year: p[0], month: p[1], day: p[2])
    }

    /// День момента [ms] в часовом поясе [zone] (как Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()).
    public static func of(ms: Int64, zone: TimeZone) -> LocalDate {
        let seconds = floorDiv(ms, 1000)
        let offset = Int64(zone.secondsFromGMT(for: Date(timeIntervalSince1970: TimeInterval(seconds))))
        return LocalDate(epochDay: Int(floorDiv(seconds + offset, 86_400)))
    }

    public static func < (a: LocalDate, b: LocalDate) -> Bool { a.epochDay < b.epochDay }

    private static func floorDiv(_ a: Int64, _ b: Int64) -> Int64 {
        let q = a / b
        return (a % b != 0 && (a < 0) != (b < 0)) ? q - 1 : q
    }
}
