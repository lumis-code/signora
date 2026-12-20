import Foundation

// Порт ui/onboarding/OnboardingViewModel.kt без UI: шаги онбординга, пропуски, тест уровня и личный план.
// Экран SwiftUI только показывает состояние и вызывает методы. Проверяется тестами на Linux
// (шаги и пропуски — CoreUnitTests, тест уровня и план — золотые сценарии из Kotlin, rules.json → onboarding).

/// Шаги онбординга. Необязательные можно пропустить.
public enum OnboardingStep: String, CaseIterable, Sendable {
    /// Знакомство с Signify.
    case welcome
    /// Язык интерфейса (предложен язык телефона, можно сменить).
    case appLanguage = "app_language"
    /// Изучаемый жестовый язык.
    case signLanguage = "sign_language"
    case goal, level, daily, reminder, placement, plan

    /// Можно ли пропустить шаг («Пропустить» в верхней панели).
    public var optional: Bool {
        switch self {
        case .goal, .level, .reminder, .placement: true
        default: false
        }
    }
}

public final class OnboardingFlow {
    /// Защита от двойного нажатия «Дальше» (короче анимации перехода в 250 мс).
    public static let moveGuardMs: Int64 = 200
    /// Время напоминания на выбор (как на Android).
    public static let reminderTimes = [ReminderTime(hour: 8, minute: 0), ReminderTime(hour: 13, minute: 0),
                                       ReminderTime(hour: 19, minute: 0), ReminderTime(hour: 21, minute: 0)]

    public private(set) var step: OnboardingStep = .welcome
    /// Направление последнего перехода: вперёд — экран уезжает влево, назад — вправо.
    public private(set) var forward = true
    public private(set) var profile: UserProfile

    /// Тест уровня идёт (nil — ещё не начат или пропущен).
    public private(set) var placement: PlacementTest?
    /// Выбранный ответ на показанный вопрос.
    public private(set) var placementPicked: String?
    /// Ответ проверен: на экране тот же вопрос с подсветкой верного варианта.
    public private(set) var placementRevealed = false
    /// В курсе пока слишком мало уроков для теста уровня.
    public private(set) var placementUnavailable = false
    /// Курса изучаемого языка нет (на Android — ошибка COURSE_NOT_FOUND).
    public private(set) var courseMissing = false
    public private(set) var course: Course?
    public private(set) var plan: LearningPlan?

    /// Вызывается после каждого изменения состояния.
    public var onChange: () -> Void = {}

    private let content: ContentLibrary
    private let clock: () -> Int64
    private var lastMoveMs: Int64?

    public init(content: ContentLibrary, profile: UserProfile = UserProfile(),
                clock: @escaping () -> Int64 = { Int64(Date().timeIntervalSince1970 * 1000) }) {
        self.content = content
        self.profile = profile
        self.clock = clock
    }

    /// Шаги, которые реально покажем (тест уровня только не новичкам).
    public var steps: [OnboardingStep] {
        OnboardingStep.allCases.filter { $0 != .placement || (profile.selfLevel != nil && profile.selfLevel != .new) }
    }

    public var stepNumber: Int { steps.firstIndex(of: step) ?? -1 }
    /// Доля пройденного для полосы сверху (0 на первом шаге, 1 на плане).
    public var progress: Double { Double(max(stepNumber, 0)) / Double(max(steps.count - 1, 1)) }

    /// Вопрос на экране: после ответа тест уже сдвинулся вперёд, а показан отвеченный вопрос.
    public var placementShown: PlacementTest.Item? {
        guard let t = placement else { return nil }
        return placementRevealed ? t.lastAsked : t.current
    }

    /// Номер показанного вопроса (с 1).
    public var placementNumber: Int {
        guard let t = placement else { return 0 }
        return placementRevealed ? t.position : t.position + 1
    }

    // MARK: ответы

    /// Только доступный язык: у «Скоро» курса ещё нет.
    public func selectSignLanguage(_ language: SignLanguage) {
        if language.available { edit { $0.languageCode = language.id } }
    }
    public func selectGoal(_ goal: LearningGoal) { edit { $0.goal = goal } }
    public func selectLevel(_ level: SelfLevel) { edit { $0.selfLevel = level } }
    public func selectDaily(_ goal: DailyGoal) { edit { $0.dailyGoal = goal } }
    public func selectReminder(_ time: ReminderTime?) { edit { $0.reminder = time } }

    /// Пропустить шаг: сбрасываем его ответ и идём дальше.
    public func skip() {
        switch step {
        case .goal: edit { $0.goal = nil }
        case .level: edit { $0.selfLevel = nil }
        case .reminder: edit { $0.reminder = nil }
        case .placement: edit { $0.placement = nil }
        default: break
        }
        next()
    }

    // MARK: переходы

    public func next() {
        let all = steps
        guard let i = all.firstIndex(of: step), let nextStep = all.at(i + 1), canMove() else { return }
        step = nextStep
        forward = true
        if nextStep == .plan { buildPlan() }
        onChange()
    }

    public func back() {
        let all = steps
        guard let i = all.firstIndex(of: step), let prev = all.at(i - 1), canMove() else { return }
        step = prev
        forward = false
        if prev == .placement { resetPlacement() }
        onChange()
    }

    /// Двойное нажатие «Дальше» не должно перескакивать шаг.
    private func canMove() -> Bool {
        let now = clock()
        if let last = lastMoveMs, now - last < Self.moveGuardMs { return false }
        lastMoveMs = now
        return true
    }

    // MARK: тест уровня

    public func startPlacement() {
        courseMissing = false
        guard let course = courseForProfile() else {
            courseMissing = true
            onChange()
            return
        }
        self.course = course
        let lessons = course.modules.flatMap(\.lessons).compactMap { content.lesson(id: $0.id) }
        let test = PlacementTest(course: course, lessons: lessons)
        if test.isMeaningful {
            placement = test
            placementPicked = nil
            placementRevealed = false
        } else {
            placementUnavailable = true
        }
        onChange()
    }

    public func pickPlacement(_ option: String) {
        guard let test = placement, !placementRevealed else { return }
        test.answer(option)
        placementPicked = option
        placementRevealed = true
        onChange()
    }

    public func continuePlacement() {
        guard let test = placement else { return }
        if test.isFinished {
            edit { $0.placement = test.result(nowMs: clock()) }
            next()
        } else {
            placementPicked = nil
            placementRevealed = false
            onChange()
        }
    }

    private func resetPlacement() {
        placement = nil
        placementPicked = nil
        placementRevealed = false
    }

    // MARK: план и завершение

    private func buildPlan() {
        guard let course = course ?? courseForProfile() else {
            courseMissing = true
            return
        }
        self.course = course
        courseMissing = false
        plan = PlanGenerator.build(profile: profile, course: course,
                                   availableLessonIds: content.availableLessonIds(language: profile.signLanguageId),
                                   completedLessonIds: [])
    }

    /// Профиль, который сохранить по кнопке «Начать учиться»: онбординг пройден.
    public func finishedProfile() -> UserProfile {
        var p = profile
        p.onboardingCompleted = true
        return p
    }

    /// Курс изучаемого языка (LocalCourseCatalog.courseFor на Android).
    private func courseForProfile() -> Course? {
        guard let language = SignLanguages.byId(profile.signLanguageId), language.available, let id = language.courseId else { return nil }
        return content.course(language: id)
    }

    private func edit(_ change: (inout UserProfile) -> Void) {
        change(&profile)
        onChange()
    }
}

extension ReminderTime {
    /// «19:00».
    public var label: String {
        (hour < 10 ? "0" : "") + "\(hour):" + (minute < 10 ? "0" : "") + "\(minute)"
    }
}
