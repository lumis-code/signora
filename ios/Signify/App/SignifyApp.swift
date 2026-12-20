import SwiftUI
import UIKit

/// Точка входа iOS-приложения Signify. Android-приложение (app/) — отдельное и не зависит от этого кода.
@main
struct SignifyApp: App {
    @StateObject private var env = AppEnvironment.fromLaunchArguments()
    @Environment(\.scenePhase) private var scenePhase

    var body: some Scene {
        WindowGroup {
            RootView()
                .id(env.locale)
                .environmentObject(env)
                .environment(\.signifyStrings, env.strings)
                .signifyTheme(env.themeMode)
                .onChange(of: scenePhase) { phase in
                    switch phase {
                    case .active:
                        // Как на Android: при возвращении в приложение проверяем пропущенные дни (заморозки серии).
                        env.settleStreak()
                        // Напоминания на новый день и после уроков; разрешение могли включить в настройках iPhone.
                        env.rescheduleReminders()
                    case .background:
                        enterBackground()
                    default:
                        break
                    }
                }
                // Система просит память: модели распознавания выгружаются (если сейчас не идёт проверка жеста).
                .onReceive(NotificationCenter.default.publisher(for: UIApplication.didReceiveMemoryWarningNotification)) { _ in
                    env.signCheck.releaseModels()
                }
                // Приложение закрывают: дописать журнал на диск.
                .onReceive(NotificationCenter.default.publisher(for: UIApplication.willTerminateNotification)) { _ in
                    env.store.flush()
                }
        }
    }

    /// Ушли из приложения: журнал дописывается на диск, модели выгружаются, напоминания перепланируются.
    /// Перепланировка асинхронная, поэтому идёт внутри фоновой задачи: система не усыпит приложение посреди неё.
    @MainActor private func enterBackground() {
        env.store.flush()
        env.signCheck.releaseModels()
        let background = BackgroundTask(name: "reminders")
        let env = env
        env.rescheduleReminders()
        Task { @MainActor in
            await env.remindersSettled()
            background.end()
        }
    }
}

/// Фоновая задача iOS: заканчивается один раз — по готовности или когда время, данное системой, вышло.
@MainActor private final class BackgroundTask {
    private var id = UIBackgroundTaskIdentifier.invalid

    init(name: String) {
        id = UIApplication.shared.beginBackgroundTask(withName: name) { [weak self] in self?.end() }
    }

    func end() {
        guard id != .invalid else { return }
        UIApplication.shared.endBackgroundTask(id)
        id = .invalid
    }
}
