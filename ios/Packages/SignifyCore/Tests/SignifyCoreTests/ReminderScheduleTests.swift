import Foundation
import XCTest
@testable import SignifyCore

/// Расписание ежедневного напоминания (задача В1): какое время, сегодня или завтра, какой текст.
final class ReminderScheduleTests: XCTestCase {
    /// Уральск, UTC+5 без перехода на летнее время.
    private let zone = TimeZone(identifier: "Asia/Oral")!
    private let evening = ReminderTime(hour: 19, minute: 0)

    /// Момент: день [day] декабря 2026, hh:mm:ss по Уральску.
    private func at(_ day: Int, _ h: Int, _ m: Int, _ s: Int = 0) -> Int64 {
        let local = Int64(LocalDate(year: 2026, month: 12, day: day).epochDay) * 86_400 + Int64(h * 3600 + m * 60 + s)
        return (local - 5 * 3600) * 1000
    }

    private func date(_ day: Int) -> LocalDate { LocalDate(year: 2026, month: 12, day: day) }

    func testTodayWhenTimeIsStillAhead() {
        let fires = ReminderSchedule.plan(time: evening, nowMs: at(20, 10, 0), zone: zone, lessonFinishTimesMs: [], completedLessonIds: [])
        XCTAssertEqual(fires.count, ReminderSchedule.daysAhead)
        XCTAssertEqual(fires.first, ReminderFire(day: date(20), time: evening, message: .regular))
        XCTAssertEqual(fires.map(\.day), (0..<ReminderSchedule.daysAhead).map { date(20).plusDays($0) }, "каждый день подряд")
        XCTAssertTrue(fires.allSatisfy { $0.time == evening }, "время из профиля")
    }

    func testTomorrowWhenTimeHasPassedOrIsNow() {
        // Как Android (delayUntil): ровно 19:00:00 — уже не «позже», значит завтра.
        for now in [at(20, 19, 0), at(20, 19, 0, 30), at(20, 23, 59)] {
            let fires = ReminderSchedule.plan(time: evening, nowMs: now, zone: zone, lessonFinishTimesMs: [], completedLessonIds: [])
            XCTAssertEqual(fires.first?.day, date(21))
        }
        let justBefore = ReminderSchedule.plan(time: evening, nowMs: at(20, 18, 59, 59), zone: zone, lessonFinishTimesMs: [], completedLessonIds: [])
        XCTAssertEqual(justBefore.first?.day, date(20))
    }

    func testNoReminderTodayAfterLessonToday() {
        let fires = ReminderSchedule.plan(time: evening, nowMs: at(20, 10, 0), zone: zone,
                                          lessonFinishTimesMs: [at(20, 8, 30)], completedLessonIds: ["alphabet-02"])
        XCTAssertEqual(fires.first?.day, date(21), "урок сегодня пройден — сегодня не напоминаем")
        XCTAssertEqual(fires.count, ReminderSchedule.daysAhead, "с завтра напоминания идут как обычно")
    }

    func testLessonYesterdayOrLateNightDoesNotCount() {
        // 23:30 19-го по Уральску — это 18:30 UTC того же дня: вчерашний урок, а не сегодняшний.
        let fires = ReminderSchedule.plan(time: evening, nowMs: at(20, 10, 0), zone: zone,
                                          lessonFinishTimesMs: [at(19, 23, 30)], completedLessonIds: [])
        XCTAssertEqual(fires.first?.day, date(20))
        XCTAssertFalse(ReminderSchedule.lessonDoneToday(finishTimesMs: [at(19, 23, 30)], today: date(20), zone: zone))
        XCTAssertTrue(ReminderSchedule.lessonDoneToday(finishTimesMs: [at(20, 0, 1)], today: date(20), zone: zone))
    }

    func testOffMeansNothing() {
        XCTAssertTrue(ReminderSchedule.plan(time: nil, nowMs: at(20, 10, 0), zone: zone, lessonFinishTimesMs: [], completedLessonIds: []).isEmpty)
        XCTAssertTrue(ReminderSchedule.plan(time: evening, nowMs: at(20, 10, 0), zone: zone, lessonFinishTimesMs: [], completedLessonIds: [], days: 0).isEmpty)
    }

    func testMorningTimeAndMonthBoundary() {
        let morning = ReminderTime(hour: 8, minute: 0)
        let fires = ReminderSchedule.plan(time: morning, nowMs: at(31, 9, 0), zone: zone, lessonFinishTimesMs: [], completedLessonIds: [], days: 2)
        XCTAssertEqual(fires.map(\.day), [LocalDate(year: 2027, month: 1, day: 1), LocalDate(year: 2027, month: 1, day: 2)])
    }

    /// Текст как ReminderWorker на Android: глава 2 только что открылась — зовём сказать «привет».
    func testWordsTextRightAfterChapterTwoOpens() {
        let opened = ReminderSchedule.plan(time: evening, nowMs: at(20, 10, 0), zone: zone, lessonFinishTimesMs: [],
                                           completedLessonIds: [ChapterGate.gateLevel])
        XCTAssertTrue(opened.allSatisfy { $0.message == .words })
        let started = ReminderSchedule.plan(time: evening, nowMs: at(20, 10, 0), zone: zone, lessonFinishTimesMs: [],
                                            completedLessonIds: [ChapterGate.gateLevel, ChapterGate.wordsFirstLevel])
        XCTAssertTrue(started.allSatisfy { $0.message == .regular })
        XCTAssertEqual(ReminderMessage.regular.rawValue, "reminder_text", "имена строк из Android strings.xml")
        XCTAssertEqual(ReminderMessage.words.rawValue, "reminder_text_words")
    }
}
