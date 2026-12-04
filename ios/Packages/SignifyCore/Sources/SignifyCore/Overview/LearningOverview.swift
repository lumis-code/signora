// Порт ui/home/HomeViewModel.kt (overview): курс + прогресс → то, что видит ученик
// на главной, в карте обучения и на экране прогресса. Чистая функция, без UI.

public enum LessonStatus: Equatable, Sendable {
    case done, next, available, comingSoon
    /// Уровень есть, но закрыт: глава 2 ждёт уровня «А, Б, В» или прошлого уровня (ChapterGate).
    case locked
}

/// Буква уровня (см. LetterItem на Android).
public struct LetterItem: Equatable, Sendable {
    public var char: String
    /// Букву можно учить: есть урок или её знает модель распознавания.
    public var ready: Bool
    public var practised: Bool = false
    public var aiVerified: Bool = false
    public var hasVideo: Bool = false
}

public struct LessonItem: Equatable, Sendable {
    public var id: String
    public var title: String
    public var status: LessonStatus
    public var goal: String?
    public var letters: [LetterItem] = []
    /// У части букв ещё нет обучающего видео (урок от этого не блокируется).
    public var partial: Bool { !letters.isEmpty && letters.contains { !$0.hasVideo } }
    public var lettersReady: Int { letters.filter(\.ready).count }
}

public struct ModuleItem: Equatable, Sendable {
    public var id: String
    public var title: String
    public var description: String
    public var stub: Bool
    public var lessons: [LessonItem]
    /// Номер главы (1, 2, …).
    public var number: Int
    public var outcomes: [String]
    public var doneCount: Int { lessons.filter { $0.status == .done }.count }
    public var progress: Double { lessons.isEmpty ? 0 : Double(doneCount) / Double(lessons.count) }
}

public struct LearningOverview: Equatable, Sendable {
    public var profile: UserProfile
    public var course: Course
    public var plan: LearningPlan
    public var summary: ProgressSummary
    public var modules: [ModuleItem]
    public var nextLesson: LessonItem?

    public var dailyProgress: Double { min(max(Double(summary.todayMinutes) / Double(profile.dailyGoal.minutes), 0), 1) }
    public var dailyGoalReached: Bool { summary.todayMinutes >= profile.dailyGoal.minutes }

    /// Текущая глава: где следующий уровень, иначе стартовая глава плана.
    public var currentChapter: ModuleItem? {
        modules.first { m in m.lessons.contains { $0.status == .next } } ?? modules.first { $0.id == plan.startModule.id }
    }

    /// Глава и номер уровня по id урока.
    public func locate(_ levelId: String) -> (ModuleItem, Int)? {
        for m in modules { if let i = m.lessons.firstIndex(where: { $0.id == levelId }) { return (m, i) } }
        return nil
    }

    public static func build(profile: UserProfile, course: Course, available: Set<String>, summary: ProgressSummary,
                             materialSigns: Set<String> = [], videoSigns: Set<String> = []) -> LearningOverview {
        let plan = PlanGenerator.build(profile: profile, course: course, availableLessonIds: available, completedLessonIds: summary.completedLessonIds)
        let (availableAll, completedAll) = PlanGenerator.levelSets(course: course, available: available, completed: summary.completedLessonIds)
        let locked = ChapterGate.locked(course: course, completed: completedAll)
        let modules = course.modules.enumerated().map { index, m in
            ModuleItem(
                id: m.id, title: m.title, description: m.description, stub: m.stub,
                lessons: m.lessons.map { ref in
                    let status: LessonStatus
                    if completedAll.contains(ref.id) { status = .done }
                    else if !availableAll.contains(ref.id) { status = .comingSoon }
                    else if locked.contains(ref.id) { status = .locked }
                    else if ref.id == plan.nextLessonId { status = .next }
                    else { status = .available }
                    return LessonItem(
                        id: ref.id, title: ref.title, status: status, goal: ref.goal,
                        letters: ref.letters.map { l in
                            let ready = materialSigns.contains(l.signId)
                            return LetterItem(
                                char: l.char, ready: ready,
                                practised: ready && (summary.practisedSignIds.contains(l.signId) || summary.aiVerifiedSignIds.contains(l.signId)),
                                aiVerified: ready && summary.aiVerifiedSignIds.contains(l.signId),
                                hasVideo: videoSigns.contains(l.signId))
                        })
                },
                number: index + 1, outcomes: m.outcomes)
        }
        let next = modules.flatMap(\.lessons).first { $0.status == .next }
        return LearningOverview(profile: profile, course: course, plan: plan, summary: summary, modules: modules, nextLesson: next)
    }
}

extension ContentLibrary {
    /// Обзор для языка профиля (как HomeViewModel.state). nil — курса нет.
    public func overview(profile: UserProfile, summary: ProgressSummary) -> LearningOverview? {
        let language = profile.signLanguageId
        guard let course = course(language: language) else { return nil }
        return LearningOverview.build(profile: profile, course: course, available: availableLessonIds(language: language), summary: summary,
                                      materialSigns: materialSignIds().union(recognizableSignIds()), videoSigns: videoSignIds())
    }
}
