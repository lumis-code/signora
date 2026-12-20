// Порт domain/placement/PlacementTest.kt: короткий тест уровня, стоп после двух ошибок подряд.
// Пока контент демонстрационный, тест ничего реально не измеряет.

public final class PlacementTest {
    public struct Item: Equatable, Sendable {
        public var lessonId: String, moduleId: String, exercise: Exercise.Recognize, mock: Bool
    }

    public static let minItems = 3
    public let items: [Item]
    private let course: Course
    private var index = 0
    private var correct = 0
    private var streakWrong = 0
    private var firstFailed: Item?

    /// Меньше minItems вопросов — тест ничего не скажет, честнее его не проводить.
    public var isMeaningful: Bool { items.count >= Self.minItems }

    public init(course: Course, lessons: [Lesson], maxItems: Int = 8) {
        self.course = course
        var byId = [String: Lesson]()
        for l in lessons { byId[l.id] = l }  // как associateBy: последний с тем же id
        var candidates = [Item]()
        for module in course.modules where !module.stub {
            for ref in module.lessons {
                guard let lesson = byId[ref.id] else { continue }
                if let first = lesson.exercises.lazy.compactMap({ e -> Exercise.Recognize? in if case .recognize(let r) = e { return r } else { return nil } }).first {
                    candidates.append(Item(lessonId: ref.id, moduleId: module.id, exercise: first, mock: lesson.mock))
                }
            }
        }
        items = candidates.count <= maxItems ? candidates : (0..<maxItems).map { candidates[$0 * candidates.count / maxItems] }
    }

    public var isFinished: Bool { index >= items.count || streakWrong >= 2 }
    public var current: Item? { isFinished ? nil : items[index] }
    /// Последний заданный вопрос.
    public var lastAsked: Item? { items.at(index - 1) }
    public var position: Int { index }

    @discardableResult
    public func answer(_ option: String) -> Bool {
        guard let item = current else { return false }
        let ok = option == item.exercise.answer
        if ok { correct += 1; streakWrong = 0 } else { streakWrong += 1; if firstFailed == nil { firstFailed = item } }
        index += 1
        return ok
    }

    /// Старт: модуль и урок первого задания с ошибкой; без ошибок — последний модуль с уроками.
    public func result(nowMs: Int64) -> PlacementResult {
        let moduleId: String
        let lessonId: String?
        if let f = firstFailed { moduleId = f.moduleId; lessonId = f.lessonId }
        else if let last = items.last { moduleId = last.moduleId; lessonId = last.lessonId }
        else { moduleId = course.modules.first?.id ?? ""; lessonId = nil }
        return PlacementResult(startModuleId: moduleId, startLessonId: lessonId, correct: correct, total: index, takenAtMs: nowMs)
    }
}
