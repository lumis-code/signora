// Порт domain/plan/PlanGenerator.kt: личный учебный план.

public struct LearningPlan: Equatable, Sendable {
    public var startModule: CourseModule
    /// Следующий урок (nil, если всё пройдено или уроков нет).
    public var nextLessonId: String?
    public var lessonsPerDay: Int
    /// Модули в порядке приоритета для цели ученика (заглушки в конце).
    public var focusModules: [CourseModule]
}

public enum PlanGenerator {
    /// Курс без модулей (битый или ещё не загружен): план без уроков вместо падения.
    static let emptyModule = CourseModule(id: "", title: "", description: "", outcomes: [], goals: [], lessons: [], stub: true)

    public static func lessonsPerDay(_ goal: DailyGoal) -> Int {
        switch goal { case .light: 1; case .regular: 2; case .intense: 3 }
    }

    /// Уровень из букв считается пройденным и тогда, когда пройдены старые уроки всех его букв.
    public static func levelSets(course: Course, available: Set<String>, completed: Set<String>) -> (Set<String>, Set<String>) {
        let levels = course.modules.flatMap(\.lessons).filter { !$0.letters.isEmpty }
        let done = levels.filter { l in
            completed.contains(l.id) || l.letters.allSatisfy { !$0.legacyLessonId.isEmpty && completed.contains($0.legacyLessonId) }
        }.map(\.id)
        return (available, completed.union(done))
    }

    public static func build(profile: UserProfile, course: Course, availableLessonIds: Set<String>, completedLessonIds: Set<String>) -> LearningPlan {
        let (allAvailable, completed) = levelSets(course: course, available: availableLessonIds, completed: completedLessonIds)
        // Закрытые уровни главы 2 в план не попадают.
        let available = allAvailable.subtracting(ChapterGate.locked(course: course, completed: completed))
        let modules = course.modules
        let start = profile.placement.flatMap { p in modules.first { $0.id == p.startModuleId } } ?? modules.first ?? emptyModule
        let goal = profile.goal
        let focus = modules.enumerated().sorted { a, b in
            let ka = (a.element.stub ? 1 : 0, goal != nil && a.element.goals.contains(goal!) ? 0 : 1, a.offset)
            let kb = (b.element.stub ? 1 : 0, goal != nil && b.element.goals.contains(goal!) ? 0 : 1, b.offset)
            return ka < kb
        }.map(\.element)
        let startLesson = profile.placement?.startLessonId
        let startIndex = modules.firstIndex(of: start) ?? 0
        let ordered = modules.dropFirst(startIndex).flatMap(\.lessons)
        // id из теста может быть старым id урока буквы: ищем уровень, в который он входит.
        let startRef = startLesson.flatMap { id in ordered.first { r in r.id == id || r.letters.contains { $0.legacyLessonId == id } }?.id }
        var fromStart = ordered
        if let startRef {
            let dropped = Array(ordered.drop { $0.id != startRef })
            fromStart = dropped.isEmpty ? ordered : dropped
        }
        let next = fromStart.first { available.contains($0.id) && !completed.contains($0.id) }
            ?? ordered.first { available.contains($0.id) && !completed.contains($0.id) }
        return LearningPlan(startModule: start,
                            nextLessonId: ChapterGate.interleave(course: course, available: available, completed: completed, next: next?.id),
                            lessonsPerDay: lessonsPerDay(profile.dailyGoal), focusModules: focus)
    }
}
