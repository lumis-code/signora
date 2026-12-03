import Foundation
import Observation
import RecognitionAPI
import SignifyCore
import SignifyData

/// Все зависимости приложения в одном месте (как AppContainer на Android).
@Observable
final class AppEnvironment {
    let content: ContentLibrary
    let store: JournalStore
    let profileStore: ProfileStore
    let attemptLog: AttemptLog
    let economy: EconomyRepository
    let achievements: AchievementRepository
    let recognizer: SignRecognizer
    /// false, пока нет настоящего распознавателя: камера в уроке = тренировка без проверки ИИ.
    let aiCheckEnabled: Bool
    let strings: L10n

    var themeMode: ThemeMode { didSet { profileStore.themeMode = themeMode } }
    var locale: AppLocale { didSet { profileStore.appLocale = locale; strings.locale = locale } }
    var profile: UserProfile { didSet { profileStore.profile = profile } }

    init(content: ContentLibrary, store: JournalStore, profileStore: ProfileStore, recognizer: SignRecognizer, clock: AppClock = .system) {
        self.content = content
        self.store = store
        self.profileStore = profileStore
        self.recognizer = recognizer
        aiCheckEnabled = RecognizerProvider.aiCheckEnabled(recognizer)
        attemptLog = AttemptLog(store: store, clock: clock)
        economy = EconomyRepository(store: store, clock: clock)
        achievements = AchievementRepository(store: store, content: content, dailyGoalMinutes: { profileStore.profile.dailyGoal.minutes }, clock: clock)
        themeMode = profileStore.themeMode
        profile = profileStore.profile
        // Первый запуск: язык телефона, если поддерживаем; у тех, кто уже учился, — русский (как на Android).
        let resolved = profileStore.appLocale ?? AppLocale.resolveFirstRun(systemTags: Locale.preferredLanguages,
                                                                           existingUser: !store.runs().isEmpty)
        locale = resolved
        strings = L10n(locale: resolved)
        if profileStore.appLocale == nil { profileStore.appLocale = resolved }
    }

    /// Настоящее приложение: контент из бандла, журналы на телефоне, настройки в UserDefaults.
    static func live() -> AppEnvironment {
        let resources = Bundle.main.resourceURL ?? URL(fileURLWithPath: ".")
        let recognizer = RecognizerProvider.create()
        let coverage = RecognizerProvider.coverage(resources: resources)
        let content = ContentLibrary(source: DirectoryContentSource(bundleResources: resources), recognizable: { coverage })
        return AppEnvironment(content: content, store: StorageProvider.journalStore(), profileStore: ProfileStore(kv: UserDefaults.standard),
                              recognizer: recognizer)
    }

    func settleStreak() { economy.settleStreak() }
}
