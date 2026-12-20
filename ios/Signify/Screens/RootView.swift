import SignifyCore
import SwiftUI

/// Адреса экранов внутри вкладок (Routes на Android). Урок открывается поверх всего (fullScreenCover).
enum Route: Hashable {
    case chapter(String)
    case level(String)
    case shop
    case achievements
    case demo
}

enum Tab: Hashable { case home, course, progress, settings }

/// Корень: первый запуск — онбординг, дальше — вкладки (startDestination в SignoraNavHost на Android).
struct RootView: View {
    @EnvironmentObject private var env: AppEnvironment
    @Environment(\.signifyReduceMotion) private var reduceMotion

    var body: some View {
        ZStack {
            if env.showsOnboarding {
                OnboardingScreen(model: env.onboarding)
                    .transition(MotionTransition.appear(reduceMotion: reduceMotion))
            } else {
                MainTabs()
                    .transition(MotionTransition.appear(reduceMotion: reduceMotion))
            }
        }
    }
}

/// Четыре вкладки, как на Android (Главная, Курс, Прогресс, Настройки).
/// Переходы — нативные iOS (стек навигации со свайпом назад); на вложенных экранах вкладки скрыты, как на Android.
private struct MainTabs: View {
    @EnvironmentObject private var env: AppEnvironment
    @State private var tab: Tab = .home
    @State private var homePath: [Route] = []
    @State private var coursePath: [Route] = []
    @State private var progressPath: [Route] = []
    @State private var settingsPath: [Route] = []
    @State private var routed = false

    var body: some View {
        TabView(selection: $tab) {
            NavigationStack(path: $homePath) { HomeScreen().routes() }
                .tabItem { Label(env.strings("tab_home"), systemImage: tab == .home ? "house.fill" : "house") }
                .tag(Tab.home)
            NavigationStack(path: $coursePath) { CourseScreen().routes() }
                .tabItem { Label(env.strings("tab_course"), systemImage: tab == .course ? "map.fill" : "map") }
                .tag(Tab.course)
            NavigationStack(path: $progressPath) { ProgressScreen().routes() }
                .tabItem { Label(env.strings("tab_progress"), systemImage: "chart.line.uptrend.xyaxis") }
                .tag(Tab.progress)
            NavigationStack(path: $settingsPath) { SettingsScreen().routes() }
                .tabItem { Label(env.strings("tab_settings"), systemImage: tab == .settings ? "gearshape.fill" : "gearshape") }
                .tag(Tab.settings)
        }
        .tint(SignifyColor.accentText)
        .fullScreenCover(item: $env.openLesson) { launch in
            LessonScreen(lessonId: launch.id, camera: env.previewCameraAdvice.map(CameraModel.preview) ?? CameraModel())
                .environmentObject(env).environment(\.signifyStrings, env.strings).signifyTheme(env.themeMode)
        }
        .onAppear(perform: applyInitialRoute)
    }

    /// Экран для скриншотов в CI (-route). В обычном запуске ничего не делает.
    private func applyInitialRoute() {
        guard !routed, let route = env.initialRoute else { return }
        routed = true
        switch route {
        case "course": tab = .course
        case "progress": tab = .progress
        case "settings": tab = .settings
        case "shop": homePath = [.shop]
        case "achievements": tab = .progress; progressPath = [.achievements]
        case "level": homePath = [.level(env.overview()?.nextLesson?.id ?? "alphabet-01")]
        case "chapter": tab = .course; coursePath = [.chapter(ChapterGate.wordsModule)]
        case "demo": tab = .settings; settingsPath = [.demo]
        case let r where r.hasPrefix("lesson:"): env.openLesson = LessonLaunch(id: String(r.dropFirst("lesson:".count)))
        case "result": openPreview(env.overview()?.nextLesson?.id ?? ChapterGate.gateLevel, stop: .result)
        case let r where r.hasPrefix("exercise:"): openPreview(exerciseType: String(r.dropFirst("exercise:".count)), wrong: false)
        case let r where r.hasPrefix("feedback:"): openPreview(exerciseType: String(r.dropFirst("feedback:".count)), wrong: true)
        // Подсказка поверх камеры (Н6): задание с камерой, камера и подсказка — подделка (env.previewCameraAdvice).
        case let r where r.hasPrefix(CameraHintPreview.prefix): openPreview(exerciseType: "practice", wrong: false)
        default: tab = .home
        }
    }

    /// Урок с остановкой на нужном задании или на итоге (только режим просмотра).
    private func openPreview(_ lessonId: String, stop: LessonPreviewStop) {
        env.previewLessonStop = stop
        env.openLesson = LessonLaunch(id: lessonId)
    }

    /// Нет урока с заданием этого типа — остаётся главная.
    private func openPreview(exerciseType: String, wrong: Bool) {
        guard let id = env.previewLessonId(exerciseType: exerciseType) else { return }
        openPreview(id, stop: LessonPreviewStop(exerciseType: exerciseType, wrongAnswer: wrong))
    }
}

/// Урок, открытый поверх вкладок.
struct LessonLaunch: Identifiable, Hashable { let id: String }

private struct RouteDestinations: ViewModifier {
    func body(content: Content) -> some View {
        content.navigationDestination(for: Route.self) { route in
            Group {
                switch route {
                case .chapter(let id): ChapterScreen(chapterId: id)
                case .level(let id): LevelScreen(levelId: id)
                case .shop: ShopScreen()
                case .achievements: AchievementsScreen()
                case .demo: DemoLessonsScreen()
                }
            }
            .toolbar(.hidden, for: .tabBar)
            .toolbarBackground(SignifyColor.background, for: .navigationBar)
            .navigationBarTitleDisplayMode(.inline)
            // Только стрелка «назад»: системная подпись была бы на языке телефона, а не приложения.
            .toolbarRole(.editor)
        }
    }
}

extension View {
    /// Все вложенные экраны доступны из любой вкладки.
    func routes() -> some View { modifier(RouteDestinations()) }

    /// Корень вкладки: свой заголовок в контенте (как на Android), без системной панели.
    func tabRoot() -> some View {
        toolbar(.hidden, for: .navigationBar)
            .background(SignifyColor.background.ignoresSafeArea())
    }
}
