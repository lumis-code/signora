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
            let mascot = Self.sleepyMascot()
            if let mascot { content.attachments = [mascot.attachment] }
            let c = request.day.components
            let when = DateComponents(year: c.year, month: c.month, day: c.day, hour: request.time.hour, minute: request.time.minute)
            let trigger = UNCalendarNotificationTrigger(dateMatching: when, repeats: false)
            do {
                try await center.add(UNNotificationRequest(identifier: request.id, content: content, trigger: trigger))
            } catch {
                // Система не взяла уведомление — и файл картинки не забрала: убираем его сами.
                if let mascot { try? FileManager.default.removeItem(at: mascot.url) }
            }
        }
    }

    /// Сонный барс в уведомлении (журнал решений 2026-12-03: «сонный» — для напоминаний).
    /// PNG рисуется один раз за запуск; система забирает файл себе, поэтому на каждое уведомление — своя копия файла.
    private static let sleepyPng: Data? = {
        let pose = MascotPose.sleepy
        let side: CGFloat = 160
        let size = CGSize(width: side * pose.aspect, height: side)
        return MascotImages.image(pose.rawValue, size: size, scale: 2).pngData()
    }()

    /// Копия PNG во временном файле и вложение из неё. Не получилось — файл удаляется сразу.
    private static func sleepyMascot() -> (attachment: UNNotificationAttachment, url: URL)? {
        guard let png = sleepyPng else { return nil }
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("reminder-\(UUID().uuidString).png")
        guard (try? png.write(to: url)) != nil else { return nil }
        guard let attachment = try? UNNotificationAttachment(identifier: MascotPose.sleepy.rawValue, url: url) else {
            try? FileManager.default.removeItem(at: url)
            return nil
        }
        return (attachment, url)
    }
}
