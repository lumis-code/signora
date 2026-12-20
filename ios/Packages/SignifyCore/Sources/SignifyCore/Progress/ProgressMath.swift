import Foundation

// Порт domain/progress/ProgressMath.kt: подсчёты прогресса из журнала. Чистые функции.
public enum ProgressMath {
    /// Сколько дней подряд (включая сегодня или вчера) ученик проходил хотя бы один урок.
    /// Дни с заморозкой не рвут цепочку, но и не прибавляют к серии.
    public static func streakDays(runFinishTimes: [Int64], today: LocalDate, zone: TimeZone, frozenDays: Set<LocalDate> = []) -> Int {
        let active = Set(runFinishTimes.map { LocalDate.of(ms: $0, zone: zone) })
        let covered = active.union(frozenDays)
        var day = covered.contains(today) ? today : today.minusDays(1)
        var count = 0
        while covered.contains(day) {
            if active.contains(day) { count += 1 }
            day = day.minusDays(1)
        }
        return count
    }

    public static func day(_ ms: Int64, zone: TimeZone) -> LocalDate { LocalDate.of(ms: ms, zone: zone) }

    /// Минуты обучения за сегодня (минимум 1 минута за урок).
    public static func todayMinutes(_ runs: [LessonRun], today: LocalDate, zone: TimeZone) -> Int {
        runs.filter { LocalDate.of(ms: $0.finishedAtMs, zone: zone) == today }
            .reduce(0) { $0 + max(Int(($1.finishedAtMs - $1.startedAtMs) / 60_000), 1) }
    }
}
