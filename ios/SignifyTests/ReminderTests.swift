import XCTest
import SignifyCore
import SignifyData
@testable import Signify

/// Напоминания в приложении (задача В1): включить, выключить, сменить время; сохраняется после перезапуска;
/// отказ в разрешении — подсказка вместо поломки. Система уведомлений подменена MemoryReminderNotifier.
@MainActor
final class ReminderTests: XCTestCase {
    private func makeEnv(kv: KeyValueStore, notifier: MemoryReminderNotifier) -> AppEnvironment {
        let resources = Bundle.main.resourceURL!
        let content = ContentLibrary(source: DirectoryContentSource(bundleResources: resources))
        let profiles = ProfileStore(kv: kv)
        profiles.edit { $0.onboardingCompleted = true }
        return AppEnvironment(content: content, store: InMemoryJournalStore(), profileStore: profiles,
                              recognizer: RecognizerProvider.create(), reminderNotifier: notifier)
    }

    /// Ждём, пока задача напоминаний (Task на главном потоке) закончит.
    private func waitUntil(_ condition: @autoclosure () -> Bool, file: StaticString = #filePath, line: UInt = #line) async {
        var tries = 0
        while !condition(), tries < 200 {
            try? await Task.sleep(nanoseconds: 10_000_000)
            tries += 1
        }
        XCTAssertTrue(condition(), file: file, line: line)
    }

    func testEnableChangeDisableAndRestart() async {
        let kv = MemoryKeyValueStore()
        let notifier = MemoryReminderNotifier()
        let env = makeEnv(kv: kv, notifier: notifier)
        XCTAssertEqual(notifier.requestCount, 0, "при запуске разрешение не спрашивается")

        env.setReminder(ReminderTime(hour: 21, minute: 0))
        await waitUntil(!notifier.scheduled.isEmpty)
        XCTAssertEqual(notifier.requestCount, 1, "разрешение спрошено при включении")
        XCTAssertEqual(env.reminderPermission, .allowed)
        XCTAssertTrue(notifier.scheduled.allSatisfy { $0.time == ReminderTime(hour: 21, minute: 0) })
        XCTAssertEqual(notifier.scheduled.first?.title, env.strings("reminder_title"), "текст из Android strings.xml")
        XCTAssertNotEqual(notifier.scheduled.first?.title, "reminder_title")

        env.setReminder(ReminderTime(hour: 8, minute: 0))
        await waitUntil(notifier.scheduled.first?.time == ReminderTime(hour: 8, minute: 0))
        XCTAssertEqual(notifier.requestCount, 1, "второй раз не спрашиваем")

        let again = makeEnv(kv: kv, notifier: notifier)
        XCTAssertEqual(again.profile.reminder, ReminderTime(hour: 8, minute: 0), "время сохранилось после перезапуска")

        again.setReminder(nil)
        await waitUntil(notifier.scheduled.isEmpty)
        XCTAssertNil(makeEnv(kv: kv, notifier: notifier).profile.reminder, "выключено и после перезапуска")
    }

    func testDeniedKeepsTimeAndShowsHint() async {
        let notifier = MemoryReminderNotifier(grants: false)
        let env = makeEnv(kv: MemoryKeyValueStore(), notifier: notifier)
        env.setReminder(ReminderTime(hour: 19, minute: 0))
        await waitUntil(env.reminderPermission == .denied)
        XCTAssertTrue(notifier.scheduled.isEmpty)
        XCTAssertEqual(env.profile.reminder, ReminderTime(hour: 19, minute: 0), "время сохранено: включит в настройках — заработает")
        XCTAssertNotEqual(env.strings("reminder_blocked"), "reminder_blocked", "подсказка есть")
        XCTAssertNotEqual(env.strings("camera_open_settings"), "camera_open_settings")
    }

    /// Урок пройден сегодня — после закрытия урока сегодняшнее напоминание снято.
    func testLessonTodayMovesReminderToTomorrow() async throws {
        // Нужно время, которое сегодня ещё впереди (21:00 — самый поздний вариант).
        guard Calendar.current.component(.hour, from: Date()) < 21 else {
            throw XCTSkip("после 21:00 сегодняшнего напоминания нет и без урока")
        }
        let notifier = MemoryReminderNotifier(permission: .allowed)
        let env = makeEnv(kv: MemoryKeyValueStore(), notifier: notifier)
        env.setReminder(ReminderTime(hour: 21, minute: 0))
        let today = LocalDate.of(ms: Int64(Date().timeIntervalSince1970 * 1000), zone: .current)
        await waitUntil(notifier.scheduled.first?.day == today)

        env.openLesson = LessonLaunch(id: "alphabet-01")
        LessonFlow.playThrough(env.lessonFlow("alphabet-01"))
        env.openLesson = nil
        await waitUntil(notifier.scheduled.first?.day == today.plusDays(1))
    }
}
