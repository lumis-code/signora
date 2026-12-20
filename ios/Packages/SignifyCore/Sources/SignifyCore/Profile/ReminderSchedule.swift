import Foundation

// Расписание ежедневного напоминания (порт Reminders.delayUntil и ReminderWorker.reminderText с Android).
// На iOS уведомления планируются заранее на несколько дней вперёд (UNUserNotificationCenter),
// поэтому решение «напоминать ли сегодня» принимается при планировании: если урок сегодня уже пройден,
// первое напоминание — завтра. Приложение перепланирует после урока и при каждом открытии.

/// Какой текст у напоминания. Значение — имя строки из Android strings.xml.
public enum ReminderMessage: String, Sendable, CaseIterable {
    /// «Несколько минут жестового языка сегодня?»
    case regular = "reminder_text"
    /// Глава 2 только что открылась: «Сегодня скажи „привет“ на РЖЯ».
    case words = "reminder_text_words"
}

/// Одно напоминание: день и время по местному времени, текст.
public struct ReminderFire: Equatable, Sendable {
    public var day: LocalDate
    public var time: ReminderTime
    public var message: ReminderMessage
    public init(day: LocalDate, time: ReminderTime, message: ReminderMessage) { self.day = day; self.time = time; self.message = message }
}

public enum ReminderSchedule {
    /// На сколько дней вперёд планировать (у iOS лимит 64 ожидающих уведомления на приложение).
    public static let daysAhead = 14

    /// Напоминания на ближайшие [days] дней.
    /// - time: время из профиля; nil — напоминания выключены (пустой список).
    /// - nowMs, zone: сейчас и часовой пояс телефона.
    /// - lessonFinishTimesMs: когда закончены уроки (журнал); урок сегодня — сегодня не напоминаем.
    /// - completedLessonIds: пройденные уроки РЖЯ (для текста про главу 2, как на Android).
    public static func plan(time: ReminderTime?, nowMs: Int64, zone: TimeZone, lessonFinishTimesMs: [Int64],
                            completedLessonIds: Set<String>, days: Int = daysAhead) -> [ReminderFire] {
        guard let time, days > 0 else { return [] }
        let today = LocalDate.of(ms: nowMs, zone: zone)
        let doneToday = lessonDoneToday(finishTimesMs: lessonFinishTimesMs, today: today, zone: zone)
        // Как Android: если время сегодня уже наступило (или прошло), ближайшее — завтра.
        let laterToday = time.hour * 3600 + time.minute * 60 > secondOfDay(ms: nowMs, zone: zone)
        let first = laterToday && !doneToday ? today : today.plusDays(1)
        let message: ReminderMessage = ChapterGate.justUnlocked(completed: completedLessonIds) ? .words : .regular
        return (0..<days).map { ReminderFire(day: first.plusDays($0), time: time, message: message) }
    }

    /// Закончен ли сегодня хотя бы один урок.
    public static func lessonDoneToday(finishTimesMs: [Int64], today: LocalDate, zone: TimeZone) -> Bool {
        finishTimesMs.contains { LocalDate.of(ms: $0, zone: zone) == today }
    }

    /// Секунда от начала местных суток.
    static func secondOfDay(ms: Int64, zone: TimeZone) -> Int {
        let seconds = ms >= 0 ? ms / 1000 : (ms - 999) / 1000
        let offset = Int64(zone.secondsFromGMT(for: Date(timeIntervalSince1970: TimeInterval(seconds))))
        let local = (seconds + offset) % 86_400
        return Int(local < 0 ? local + 86_400 : local)
    }
}
