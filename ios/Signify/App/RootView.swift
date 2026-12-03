import SignifyCore
import SwiftUI

/// Корень: вкладки, как на Android (Главная, Курс, Прогресс, Настройки).
/// ЭТАП 1 (каркас): экраны вкладок ещё не перенесены и честно показывают «переносится» (этап 5).
struct RootView: View {
    @Environment(AppEnvironment.self) private var env

    var body: some View {
        TabView {
            InDevelopmentView(titleKey: "tab_home").tabItem { Label(env.strings("tab_home"), systemImage: "house") }
            InDevelopmentView(titleKey: "tab_course").tabItem { Label(env.strings("tab_course"), systemImage: "map") }
            InDevelopmentView(titleKey: "tab_progress").tabItem { Label(env.strings("tab_progress"), systemImage: "chart.line.uptrend.xyaxis") }
            InDevelopmentView(titleKey: "tab_settings").tabItem { Label(env.strings("tab_settings"), systemImage: "gearshape") }
        }
    }
}

/// ВРЕМЕННЫЙ экран каркаса. Явно говорит, что экран ещё переносится с Android. Удаляется на этапе 5.
struct InDevelopmentView: View {
    let titleKey: String
    @Environment(AppEnvironment.self) private var env

    var body: some View {
        NavigationStack {
            VStack(spacing: Spacing.md) {
                Mascot(pose: .thinking, height: 180)
                Text("Экран переносится с Android")
                    .font(SignifyFont.title())
                Text("Каркас iOS-версии (этап 1). Логика уроков уже на Swift и сверена с Android; экраны — этап 5.")
                    .font(SignifyFont.small())
                    .foregroundStyle(SignifyColor.onSurfaceVariant)
                    .multilineTextAlignment(.center)
            }
            .padding(Spacing.lg)
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(SignifyColor.background)
            .navigationTitle(env.strings(titleKey))
        }
    }
}
