import Foundation
import SignifyCore

// Порт data/reminder/Reminders.kt. На Android — WorkManager, на iOS — локальные уведомления
// (UNUserNotificationCenter в приложении, без сервера). Здесь только решения: когда, какой текст,
// когда спрашивать разрешение. Сама система уведомлений — за протоколом ReminderNotifier.

/// Разрешение на уведомления.
public enum ReminderPermission: Sendable, Equatable {
    /// Ещё не спрашивали.
    case notAsked
    case allowed
    /// Ученик отказал: включить можно только в настройках iPhone.
    case denied
}

/// Уведомление для системы: день и время по местному времени, заголовок и текст.
public struct ReminderRequest: Equatable, Sendable {
    public var id: String
    public var day: LocalDate
    public var time: ReminderTime
    public var title: String
    public var body: String
    public init(id: String, day: LocalDate, time: ReminderTime, title: String, body: String) {
        self.id = id; self.day = day; self.time = time; self.title = title; self.body = body
    }
}

/// Система уведомлений телефона (в приложении — UNUserNotificationCenter, в тестах — MemoryReminderNotifier).
public protocol ReminderNotifier: AnyObject {
    func permission() async -> ReminderPermission
    /// Показать системный вопрос «Разрешить уведомления?». true — разрешили.
    func requestPermission() async -> Bool
    /// Убрать все запланированные напоминания и поставить эти.
    func replace(with requests: [ReminderRequest]) async
}

/// Ежедневное напоминание заниматься.
public final class Reminders {
    /// Начало id уведомлений напоминания (остальные уведомления приложения не трогаются).
    public static let idPrefix = "daily-reminder-"

    private let notifier: ReminderNotifier
    private let store: JournalStore
    private let clock: AppClock

    public init(notifier: ReminderNotifier, store: JournalStore, clock: AppClock = .system) {
        self.notifier = notifier; self.store = store; self.clock = clock
    }

    /// Ученик выбрал время напоминания: спросить разрешение, если ещё не спрашивали
    /// (не при первом запуске, а только здесь). Возвращает итоговое разрешение.
    public func enable() async -> ReminderPermission {
        switch await notifier.permission() {
        case .notAsked: return await notifier.requestPermission() ? .allowed : .denied
        case let p: return p
        }
    }

    public func permission() async -> ReminderPermission { await notifier.permission() }

    /// Перепланировать по времени из профиля [time] (nil — выключить). Разрешение здесь не спрашивается:
    /// без него напоминания просто снимаются. [title] и [text] — строки на языке интерфейса.
    @discardableResult
    public func schedule(time: ReminderTime?, title: String, text: (ReminderMessage) -> String) async -> ReminderPermission {
        let permission = await notifier.permission()
        // Задачу отменил новый вызов (ученик уже выбрал другое): он и поставит уведомления.
        if Task.isCancelled { return permission }
        guard time != nil, permission == .allowed else {
            await notifier.replace(with: [])
            return permission
        }
        await notifier.replace(with: requests(time: time, title: title, text: text))
        return permission
    }

    /// Уведомления на ближайшие дни (без обращения к системе).
    public func requests(time: ReminderTime?, title: String, text: (ReminderMessage) -> String) -> [ReminderRequest] {
        let runs = store.runs()
        // Текст про главу 2 — по урокам РЖЯ, как ReminderWorker на Android (summary("rsl")).
        let completed = Set(runs.filter { $0.language == "rsl" }.map(\.lessonId))
        let fires = ReminderSchedule.plan(time: time, nowMs: clock.now(), zone: clock.zone(),
                                          lessonFinishTimesMs: runs.map(\.finishedAtMs), completedLessonIds: completed)
        return fires.map {
            ReminderRequest(id: Self.idPrefix + $0.day.description, day: $0.day, time: $0.time, title: title, body: text($0.message))
        }
    }
}

/// Уведомления в памяти: для тестов и режима просмотра (скриншоты в CI без системных окон).
public final class MemoryReminderNotifier: ReminderNotifier {
    public var current: ReminderPermission
    /// Ответ на системный вопрос.
    public var grants: Bool
    public private(set) var requestCount = 0
    public private(set) var scheduled: [ReminderRequest] = []

    /// Сколько медлит каждый вызов (как настоящая система): для тестов гонки быстрых переключений. 0 — сразу.
    public var delayNanoseconds: UInt64

    public init(permission: ReminderPermission = .notAsked, grants: Bool = true, delayNanoseconds: UInt64 = 0) {
        current = permission; self.grants = grants; self.delayNanoseconds = delayNanoseconds
    }

    public func permission() async -> ReminderPermission {
        await pause()
        return current
    }

    public func requestPermission() async -> Bool {
        await pause()
        requestCount += 1
        current = grants ? .allowed : .denied
        return grants
    }

    public func replace(with requests: [ReminderRequest]) async {
        await pause()
        scheduled = requests
    }

    /// Пауза не прерывается отменой задачи: система тоже доводит начатый вызов до конца.
    private func pause() async {
        guard delayNanoseconds > 0 else { return }
        await withCheckedContinuation { (done: CheckedContinuation<Void, Never>) in
            DispatchQueue.global().asyncAfter(deadline: .now() + .nanoseconds(Int(delayNanoseconds))) { done.resume() }
        }
    }
}
