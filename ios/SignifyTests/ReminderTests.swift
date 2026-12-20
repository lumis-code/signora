import XCTest
import SignifyCore
import SignifyData
@testable import Signify

/// Напоминания в приложении (задача В1): включить, выключить, сменить время; сохраняется после перезапуска;
/// отказ в разрешении — подсказка вместо поломки. Система уведомлений подменена MemoryReminderNotifier.
@MainActor
final class ReminderTests: XCTestCase {
    private let zone = TimeZone(identifier: "Asia/Oral")!
    /// 2026-12-20 10:00 по Уральску (UTC+5): напоминание в 21:00 сегодня ещё впереди, как в RemindersTests.
    private var now: Int64 { (Int64(LocalDate(year: 2026, month: 12, day: 20).epochDay) * 86_400 + 5 * 3600) * 1000 }

    private func makeEnv(kv: KeyValueStore, notifier: MemoryReminderNotifier) -> AppEnvironment {
        let resources = Bundle.main.resourceURL!
        let content = ContentLibrary(source: DirectoryContentSource(bundleResources: resources))
        let profiles = ProfileStore(kv: kv)
        profiles.edit { $0.onboardingCompleted = true }
        let ms = now, tz = zone
        return AppEnvironment(content: content, store: InMemoryJournalStore(), profileStore: profiles,
                              recognizer: RecognizerProvider.create(), clock: AppClock(now: { ms }, zone: { tz }),
                              reminderNotifier: notifier)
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
    /// Часы подменены (10:00), поэтому тест не зависит от того, когда его запустили.
    func testLessonTodayMovesReminderToTomorrow() async {
        let notifier = MemoryReminderNotifier(permission: .allowed)
        let env = makeEnv(kv: MemoryKeyValueStore(), notifier: notifier)
        env.setReminder(ReminderTime(hour: 21, minute: 0))
        let today = LocalDate(year: 2026, month: 12, day: 20)
        await waitUntil(notifier.scheduled.first?.day == today)

        env.openLesson = LessonLaunch(id: "alphabet-01")
        LessonFlow.playThrough(env.lessonFlow("alphabet-01"))
        env.openLesson = nil
        await waitUntil(notifier.scheduled.first?.day == today.plusDays(1))
    }

    /// Задача Н5: включили 21:00 и сразу выключили — система отвечает медленно, но в итоге ничего не стоит.
    func testQuickOnThenOffLeavesNothing() async {
        // Система медленная (0,1 с на вызов): выключение успевает попасть внутрь замены.
        let notifier = MemoryReminderNotifier(permission: .allowed, delayNanoseconds: 100_000_000)
        let env = makeEnv(kv: MemoryKeyValueStore(), notifier: notifier)
        // Выключили, когда система уже ставит уведомления 21:00 (первая задача внутри replace).
        env.setReminder(ReminderTime(hour: 21, minute: 0))
        await waitUntil(notifier.replaceCount == 1)
        env.setReminder(nil)
        await env.remindersSettled()
        XCTAssertEqual(notifier.replaceCount, 2, "после начатой замены выключение сняло всё ещё раз")
        XCTAssertTrue(notifier.scheduled.isEmpty, "старая задача не оставила уведомлений после выключения")
        XCTAssertNil(env.profile.reminder)

        notifier.current = .notAsked
        notifier.delayNanoseconds = 30_000_000

        // Выключили, пока система ещё спрашивает разрешение (первая задача уже идёт).
        env.setReminder(ReminderTime(hour: 21, minute: 0))
        try? await Task.sleep(nanoseconds: 20_000_000)
        env.setReminder(nil)
        await env.remindersSettled()
        XCTAssertTrue(notifier.scheduled.isEmpty, "0 уведомлений после выключения")
        XCTAssertEqual(notifier.requestCount, 1, "вопрос уже был показан — его ответ не потерян")
        XCTAssertEqual(env.reminderPermission, .allowed)
    }

    /// Быстро сменили время: остаются только уведомления последнего выбора.
    func testQuickTimeChangeKeepsLastChoice() async {
        let notifier = MemoryReminderNotifier(permission: .allowed, delayNanoseconds: 20_000_000)
        let env = makeEnv(kv: MemoryKeyValueStore(), notifier: notifier)
        env.setReminder(ReminderTime(hour: 21, minute: 0))
        try? await Task.sleep(nanoseconds: 5_000_000)
        env.setReminder(ReminderTime(hour: 19, minute: 0))
        env.setReminder(ReminderTime(hour: 8, minute: 0))
        await env.remindersSettled()
        XCTAssertFalse(notifier.scheduled.isEmpty)
        XCTAssertTrue(notifier.scheduled.allSatisfy { $0.time == ReminderTime(hour: 8, minute: 0) })
    }

    /// Время в профиле есть, а разрешение ни разу не спрашивали: экран узнаёт об этом (кнопка «Включить»),
    /// при запуске вопрос не показывается; нажали «Включить» — разрешение спрошено и напоминания стоят.
    func testTimeWithoutPermissionAskedShowsEnable() async {
        let kv = MemoryKeyValueStore()
        ProfileStore(kv: kv).edit { $0.reminder = ReminderTime(hour: 19, minute: 0) }
        let notifier = MemoryReminderNotifier()
        let env = makeEnv(kv: kv, notifier: notifier)
        XCTAssertNil(env.reminderPermission, "до ответа системы ничего не показываем")
        env.rescheduleReminders()
        await env.remindersSettled()
        XCTAssertEqual(env.reminderPermission, .notAsked)
        XCTAssertEqual(notifier.requestCount, 0, "сам вопрос не показывается")
        XCTAssertTrue(notifier.scheduled.isEmpty)
        XCTAssertNotEqual(env.strings("reminder_not_asked"), "reminder_not_asked")
        XCTAssertNotEqual(env.strings("reminder_enable"), "reminder_enable")

        env.setReminder(env.profile.reminder)
        await env.remindersSettled()
        XCTAssertEqual(notifier.requestCount, 1)
        XCTAssertEqual(env.reminderPermission, .allowed)
        XCTAssertTrue(notifier.scheduled.allSatisfy { $0.time == ReminderTime(hour: 19, minute: 0) })
        XCTAssertFalse(notifier.scheduled.isEmpty)
    }
}
