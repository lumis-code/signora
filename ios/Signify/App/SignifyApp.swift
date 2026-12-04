import SwiftUI

/// Точка входа iOS-приложения Signify. Android-приложение (app/) — отдельное и не зависит от этого кода.
@main
struct SignifyApp: App {
    @State private var env = AppEnvironment.fromLaunchArguments()
    @Environment(\.scenePhase) private var scenePhase

    var body: some Scene {
        WindowGroup {
            RootView()
                .id(env.locale)
                .environment(env)
                .signifyTheme(env.themeMode)
                .onChange(of: scenePhase) { _, phase in
                    // Как на Android: при возвращении в приложение проверяем пропущенные дни (заморозки серии).
                    if phase == .active { env.settleStreak() }
                }
        }
    }
}
