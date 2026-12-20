import Foundation
import SignifyCore
import SignifyData
import UIKit
import UserNotifications

/// Напоминания через локальные уведомления iOS: без сервера, всё на телефоне.
/// Что и когда ставить, решает `Reminders` (SignifyData); здесь только вызовы системы.
final class SystemReminderNotifier: ReminderNotifier {
    private let center = UNUserNotificationCenter.current()

    func permission() async -> ReminderPermission {
        switch await center.notificationSettings().authorizationStatus {
        case .notDetermined: .notAsked
        case .denied: .denied
        default: .allowed
        }
    }

    func requestPermission() async -> Bool {
        (try? await center.requestAuthorization(options: [.alert, .sound])) ?? false
    }

    func replace(with requests: [ReminderRequest]) async {
        let ours = await center.pendingNotificationRequests().map(\.identifier).filter { $0.hasPrefix(Reminders.idPrefix) }
        center.removePendingNotificationRequests(withIdentifiers: ours)
        for request in requests {
            // Новый вызов отменил этот: он сам снимет и поставит всё заново, дальше добавлять незачем.
            if Task.isCancelled { return }
            let content = UNMutableNotificationContent()
            content.title = request.title
            content.body = request.body
            content.sound = .default
            if let mascot = Self.sleepyMascot() { content.attachments = [mascot] }
            let c = request.day.components
            let when = DateComponents(year: c.year, month: c.month, day: c.day, hour: request.time.hour, minute: request.time.minute)
            let trigger = UNCalendarNotificationTrigger(dateMatching: when, repeats: false)
            try? await center.add(UNNotificationRequest(identifier: request.id, content: content, trigger: trigger))
        }
    }

    /// Сонный барс в уведомлении (журнал решений 2026-12-03: «сонный» — для напоминаний).
    /// Система забирает файл себе, поэтому на каждое уведомление — своя уменьшенная копия.
    private static func sleepyMascot() -> UNNotificationAttachment? {
        let pose = MascotPose.sleepy
        let side: CGFloat = 160
        let size = CGSize(width: side * pose.aspect, height: side)
        guard let png = MascotImages.image(pose.rawValue, size: size, scale: 2).pngData() else { return nil }
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("reminder-\(UUID().uuidString).png")
        guard (try? png.write(to: url)) != nil else { return nil }
        return try? UNNotificationAttachment(identifier: pose.rawValue, url: url)
    }
}
