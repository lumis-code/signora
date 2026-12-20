import Foundation
import XCTest
import SignifyCore
@testable import SignifyData

/// Напоминания (задача В1): разрешение спрашивается только при включении, без разрешения ничего не ставится,
/// урок сегодня — первое напоминание завтра. Система уведомлений подменена MemoryReminderNotifier.
final class RemindersTests: XCTestCase {
    private let zone = TimeZone(identifier: "Asia/Oral")!
    /// 2026-12-20 10:00 по Уральску (UTC+5).
    private var now: Int64 { (Int64(LocalDate(year: 2026, month: 12, day: 20).epochDay) * 86_400 + 5 * 3600) * 1000 }
    private let evening = ReminderTime(hour: 19, minute: 0)

    private func reminders(_ notifier: MemoryReminderNotifier, store: JournalStore = InMemoryJournalStore()) -> Reminders {
        let ms = now, tz = zone
        return Reminders(notifier: notifier, store: store, clock: AppClock(now: { ms }, zone: { tz }))
    }

    private func text(_ m: ReminderMessage) -> String { m.rawValue }

    func testEnableAsksOnceAndSchedulesFromProfileTime() async {
        let notifier = MemoryReminderNotifier()
        let r = reminders(notifier)
        // Без разрешения планирование ничего не ставит и не спрашивает (не при первом запуске).
        let before = await r.schedule(time: evening, title: "Время практики", text: text)
        XCTAssertEqual(before, .notAsked)
        XCTAssertEqual(notifier.requestCount, 0)
        XCTAssertTrue(notifier.scheduled.isEmpty)

        let granted = await r.enable()
        XCTAssertEqual(granted, .allowed)
        await r.schedule(time: evening, title: "Время практики", text: text)
        XCTAssertEqual(notifier.scheduled.count, ReminderSchedule.daysAhead)
        let first = notifier.scheduled[0]
        XCTAssertEqual(first.day, LocalDate(year: 2026, month: 12, day: 20))
        XCTAssertEqual(first.time, evening)
        XCTAssertEqual(first.title, "Время практики")
        XCTAssertEqual(first.body, "reminder_text")
        XCTAssertEqual(first.id, "daily-reminder-2026-12-20")
        XCTAssertEqual(Set(notifier.scheduled.map(\.id)).count, notifier.scheduled.count, "id не повторяются")

        _ = await r.enable()
        XCTAssertEqual(notifier.requestCount, 1, "второй раз системный вопрос не показывается")
    }

    func testDeniedLeavesNothingScheduled() async {
        let notifier = MemoryReminderNotifier(grants: false)
        let r = reminders(notifier)
        let result = await r.enable()
        XCTAssertEqual(result, .denied)
        let after = await r.schedule(time: evening, title: "t", text: text)
        XCTAssertEqual(after, .denied, "экран узнаёт об отказе и показывает подсказку")
        XCTAssertTrue(notifier.scheduled.isEmpty)
    }

    func testTurnOffAndChangeTime() async {
        let notifier = MemoryReminderNotifier(permission: .allowed)
        let r = reminders(notifier)
        await r.schedule(time: evening, title: "t", text: text)
        XCTAssertFalse(notifier.scheduled.isEmpty)
        await r.schedule(time: ReminderTime(hour: 8, minute: 0), title: "t", text: text)
        XCTAssertTrue(notifier.scheduled.allSatisfy { $0.time == ReminderTime(hour: 8, minute: 0) }, "сменили время — старые сняты")
        XCTAssertEqual(notifier.scheduled.first?.day, LocalDate(year: 2026, month: 12, day: 21), "8:00 уже прошло — с завтра")
        await r.schedule(time: nil, title: "t", text: text)
        XCTAssertTrue(notifier.scheduled.isEmpty, "выключили — ничего не стоит")
    }

    /// Задачу отменил новый вызов (задача Н5): после ответа системы уведомления не ставятся и не снимаются.
    func testCancelledScheduleDoesNotTouchNotifications() async {
        let notifier = MemoryReminderNotifier(permission: .allowed, delayNanoseconds: 20_000_000)
        let r = reminders(notifier)
        let task = Task { await r.schedule(time: evening, title: "t", text: text) }
        task.cancel()
        let result = await task.value
        XCTAssertEqual(result, .allowed)
        XCTAssertTrue(notifier.scheduled.isEmpty, "отменённая задача ничего не поставила")
    }

    func testLessonTodayMovesFirstReminderToTomorrow() async {
        let store = InMemoryJournalStore()
        let ms = now, tz = zone
        let log = AttemptLog(store: store, clock: AppClock(now: { ms }, zone: { tz }))
        _ = log.finishLesson(LessonRun(lessonId: ChapterGate.gateLevel, language: "rsl", startedAtMs: now - 120_000, finishedAtMs: now - 60_000,
                                       xp: 100, correctFirstTry: 4, graded: 4))
        let notifier = MemoryReminderNotifier(permission: .allowed)
        await reminders(notifier, store: store).schedule(time: evening, title: "t", text: text)
        XCTAssertEqual(notifier.scheduled.first?.day, LocalDate(year: 2026, month: 12, day: 21))
        XCTAssertEqual(notifier.scheduled.first?.body, "reminder_text_words", "глава 2 только что открылась — текст про «привет»")
    }
}
