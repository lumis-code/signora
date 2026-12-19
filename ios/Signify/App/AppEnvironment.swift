import Foundation
import Combine
import RecognitionAPI
import SignifyCore
import SignifyData

/// Все зависимости приложения в одном месте (как AppContainer на Android).
final class AppEnvironment: ObservableObject {
    let content: ContentLibrary
    let store: JournalStore
    let profileStore: ProfileStore
    let attemptLog: AttemptLog
    let economy: EconomyRepository
    let achievements: AchievementRepository
    let recognizer: SignRecognizer
    /// Камера урока → распознаватель (один на приложение, как на Android один на урок).
    let signCheck: SignCheck
    /// false, пока нет настоящего распознавателя: камера в уроке = тренировка без проверки ИИ.
    let aiCheckEnabled: Bool
    let strings: L10n

    @Published var themeMode: ThemeMode { didSet { profileStore.themeMode = themeMode } }
    @Published var locale: AppLocale { didSet { profileStore.appLocale = locale; strings.locale = locale } }
    @Published var profile: UserProfile { didSet { profileStore.profile = profile; changed() } }
    /// Растёт после каждой записи в журнал: экраны, которые читают данные через методы ниже, перерисовываются.
    @Published private(set) var revision = 0
    /// Экран, который открыть при запуске (для скриншотов в CI: -route shop).
    var initialRoute: String?
    /// Режим просмотра: где остановить урок, который откроется первым (-route exercise:…, feedback:…, result).
    var previewLessonStop: LessonPreviewStop?
    /// Урок, открытый поверх вкладок.
    @Published var openLesson: LessonLaunch?

    init(content: ContentLibrary, store: JournalStore, profileStore: ProfileStore, recognizer: SignRecognizer, clock: AppClock = .system) {
        self.content = content
        self.store = store
        self.profileStore = profileStore
        self.recognizer = recognizer
        signCheck = SignCheck(recognizer)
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

    /// Сообщить экранам, что данные изменились.
    func changed() { revision &+= 1 }

    func settleStreak() {
        _ = economy.settleStreak()
        changed()
    }

    // MARK: данные для экранов (читают revision, поэтому обновляются сами)

    func summary() -> ProgressSummary {
        _ = revision
        return attemptLog.summary(language: profile.signLanguageId, frozenDays: economy.frozenDays())
    }

    /// Главная, карта, прогресс (HomeViewModel на Android).
    func overview() -> LearningOverview? {
        content.overview(profile: profile, summary: summary())
    }

    func wallet() -> Wallet { _ = revision; return economy.wallet() }
    func achievementsState() -> AchievementsState { _ = revision; return achievements.state() }
    func unnoticedAchievements() -> [AchievementDef] { _ = revision; return achievements.unnoticed() }
    func unnoticedFreezes() -> [LocalDate] { _ = revision; return economy.unnoticedFreezes() }

    func markAchievementsNoticed(_ ids: [String]) { achievements.markNoticed(ids); changed() }
    func markFreezesNoticed() { economy.markFreezesNoticed(); changed() }

    func lessonFlow(_ lessonId: String) -> LessonFlow {
        LessonFlow(lessonId: lessonId, content: content, log: attemptLog, achievements: achievements, aiConnected: aiCheckEnabled)
    }
}

// MARK: режим просмотра для CI (скриншоты экранов без данных ученика)

extension AppEnvironment {
    /// `-uiPreview` — журнал и настройки только в памяти (данные на телефоне не трогаются).
    /// `-theme light|dark`, `-locale ru|en`, `-route home|course|progress|settings|shop|achievements|level|chapter|demo|result`,
    /// `-route lesson:<id>` — начало урока, `-route exercise:<тип>` — первое задание этого типа (`Exercise.type`),
    /// `-route feedback:<тип>` — то же задание с неверным ответом (панель ошибки), `-route result` — итог урока.
    /// `-seedLevels N` — пройти первые N уровней алфавита настоящим движком урока (как ученик), чтобы на экранах был прогресс.
    static func fromLaunchArguments() -> AppEnvironment {
        let defaults = UserDefaults.standard
        guard ProcessInfo.processInfo.arguments.contains("-uiPreview") else { return live() }
        let resources = Bundle.main.resourceURL ?? URL(fileURLWithPath: ".")
        let recognizer = RecognizerProvider.create()
        let coverage = RecognizerProvider.coverage(resources: resources)
        let content = ContentLibrary(source: DirectoryContentSource(bundleResources: resources), recognizable: { coverage })
        let kv = MemoryKeyValueStore()
        let profiles = ProfileStore(kv: kv)
        profiles.themeMode = ThemeMode(rawValue: (defaults.string(forKey: "theme") ?? "system").uppercased()) ?? .system
        profiles.appLocale = AppLocale.byTag(defaults.string(forKey: "locale")) ?? .ru
        profiles.edit { $0.onboardingCompleted = true }
        let store = InMemoryJournalStore()
        let env = AppEnvironment(content: content, store: store, profileStore: profiles, recognizer: recognizer)
        let levels = defaults.integer(forKey: "seedLevels")
        if levels > 0, let course = content.course(language: "rsl") {
            let ids = course.modules.first { $0.id == ChapterGate.alphabetModule }?.lessons.prefix(levels).map(\.id) ?? []
            for id in ids { LessonFlow.playThrough(env.lessonFlow(id)) }
            env.achievements.markNoticed(env.achievements.unnoticed().map(\.id))
        }
        env.initialRoute = defaults.string(forKey: "route")
        env.changed()
        return env
    }
}

extension AppEnvironment {
    /// Первый урок курса (глава букв, глава слов, демо), где есть задание этого типа. Только для режима просмотра.
    func previewLessonId(exerciseType: String) -> String? {
        guard let course = content.course(language: "rsl") else { return nil }
        let ids = course.modules.flatMap { $0.lessons.map(\.id) } + course.demoLessonIds
        return ids.first { id in content.lesson(id: id)?.exercises.contains { $0.type == exerciseType } == true }
    }
}

/// Где остановить урок в режиме просмотра (скриншоты в CI): на задании нужного типа или на итоге.
/// Задания до него проходятся настоящим движком урока верными ответами, как в `-seedLevels`.
struct LessonPreviewStop: Equatable {
    /// Тип задания (`Exercise.type`); nil — пройти урок до итога.
    var exerciseType: String?
    /// Ответить на это задание неверно, чтобы была видна панель ошибки.
    var wrongAnswer = false

    static let result = LessonPreviewStop(exerciseType: nil)

    func apply(to flow: LessonFlow) {
        var steps = 0
        while case .playing(let p) = flow.state, steps < 1000 {
            steps += 1
            if p.grade == nil, let type = exerciseType, p.exercise.type == type {
                if wrongAnswer { flow.answer(Self.incorrectAnswer(p.exercise)) }
                return
            }
            if p.grade == nil { flow.answer(LessonFlow.correctAnswer(p.exercise)) }
            if case .playing(let q) = flow.state, q.grade != nil { flow.next() }
        }
    }

    /// Неверный ответ там, где он возможен; иначе верный (панель «Верно»).
    static func incorrectAnswer(_ e: Exercise) -> Answer {
        switch e {
        case .recognize(let x): return .option(x.options.first { $0 != x.answer } ?? x.answer)
        case .chooseSign(let x): return .sign(x.options.first { $0.signId != x.answerSignId }?.signId ?? x.answerSignId)
        case .trueFalse(let x): return .yesNo(!x.isMatch)
        case .recall: return .selfReport(false)
        default: return LessonFlow.correctAnswer(e)
        }
    }
}
