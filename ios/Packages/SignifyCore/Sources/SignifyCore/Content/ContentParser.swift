import Foundation

// Порт data/content/ContentParser.kt: читает JSON уроков и курса.
// Понимает формат урока v1 (watch_and_pick, repeat_on_camera) и v2 (6 типов).
// Неизвестный тип задания пропускаем, не падаем.

public enum ContentError: Error, Equatable { case invalid(String) }

public enum ContentParser {
    public static func parseLesson(_ text: String) throws -> Lesson {
        let root = try object(text)
        guard let id = str(root, "id") else { throw ContentError.invalid("У урока нет id") }
        return Lesson(id: id, title: str(root, "title") ?? "", language: str(root, "language") ?? "rsl",
                      exercises: arr(root, "exercises").compactMap { ($0 as? [String: Any]).flatMap(parseExercise) },
                      mock: bool(root, "mock"))
    }

    public static func parseCourse(_ text: String) throws -> Course {
        let root = try object(text)
        guard let id = str(root, "id") else { throw ContentError.invalid("У курса нет id") }
        let modules: [CourseModule] = arr(root, "modules").compactMap { m in
            guard let o = m as? [String: Any], let mid = str(o, "id") else { return nil }
            let lessons: [LessonRef] = arr(o, "lessons").compactMap { l in
                guard let lo = l as? [String: Any], let lid = str(lo, "id") else { return nil }
                let letters: [LetterRef] = arr(lo, "letters").compactMap { x in
                    guard let xo = x as? [String: Any], let ch = str(xo, "char"), let sign = str(xo, "sign") else { return nil }
                    return LetterRef(char: ch, signId: sign, legacyLessonId: str(xo, "legacyLesson") ?? str(xo, "lesson") ?? "")
                }
                return LessonRef(id: lid, title: str(lo, "title") ?? "", goal: str(lo, "goal"), letters: letters)
            }
            return CourseModule(id: mid, title: str(o, "title") ?? "", description: str(o, "description") ?? "",
                                outcomes: strings(o, "outcomes"),
                                goals: Set(strings(o, "goals").compactMap { LearningGoal(rawValue: $0) }),
                                lessons: lessons, stub: bool(o, "stub"))
        }
        return Course(id: id, language: str(root, "language") ?? "rsl", title: str(root, "title") ?? "", modules: modules,
                      mock: bool(root, "mock"), demoLessonIds: strings(root, "demoLessons"))
    }

    private static func parseExercise(_ o: [String: Any]) -> Exercise? {
        let video = str(o, "video") ?? "placeholder"
        let explanation = str(o, "explanation")
        switch str(o, "type") {
        case "watch_learn":
            guard let signId = str(o, "signId"), let meaning = str(o, "meaning") else { return nil }
            return .watchLearn(.init(signId: signId, video: video, meaning: meaning, explanation: explanation))
        case "recognize", "watch_and_pick":
            let options = strings(o, "options")
            guard options.count >= 2, let answer = str(o, "answer"), options.contains(answer), let signId = str(o, "signId") else { return nil }
            return .recognize(.init(signId: signId, video: video, options: options, answer: answer, explanation: explanation))
        case "choose_sign":
            let options: [SignOption] = arr(o, "options").compactMap { e in
                if let s = e as? String { return SignOption(signId: s, video: "placeholder") }
                if let eo = e as? [String: Any], let sid = str(eo, "signId") { return SignOption(signId: sid, video: str(eo, "video") ?? "placeholder") }
                return nil
            }
            guard let answer = str(o, "answer"), options.count >= 2, options.contains(where: { $0.signId == answer }), let prompt = str(o, "prompt") else { return nil }
            return .chooseSign(.init(prompt: prompt, options: options, answerSignId: answer, explanation: explanation))
        case "recall":
            guard let signId = str(o, "signId"), let prompt = str(o, "prompt") else { return nil }
            return .recall(.init(signId: signId, video: video, prompt: prompt, explanation: explanation))
        case "practice", "repeat_on_camera":
            guard let signId = str(o, "signId") else { return nil }
            return .practice(.init(signId: signId, video: video, hint: str(o, "hint") ?? str(o, "mascotHint"), explanation: explanation))
        case "conversation":
            let turns = arr(o, "turns").compactMap { ($0 as? [String: Any]).flatMap(parseTurn) }
            guard turns.contains(where: { if case .learnerChoice = $0 { return true } else { return false } }) else { return nil }
            return .conversation(.init(title: str(o, "title") ?? "Диалог", turns: turns, explanation: explanation))
        default:
            return nil
        }
    }

    private static func parseTurn(_ o: [String: Any]) -> ConversationTurn? {
        switch str(o, "speaker") {
        case "partner":
            return .partner(.init(signIds: strings(o, "signIds"), video: str(o, "video") ?? "placeholder", caption: str(o, "caption") ?? ""))
        case "learner":
            let options = strings(o, "options")
            guard options.count >= 2, let answer = str(o, "answer"), options.contains(answer) else { return nil }
            return .learnerChoice(.init(prompt: str(o, "prompt") ?? "Что ответишь?", options: options, answer: answer))
        default:
            return nil
        }
    }

    // MARK: помощники JSON (общие с VocabularyParser)

    static func object(_ text: String) throws -> [String: Any] {
        guard let o = try JSONSerialization.jsonObject(with: Data(text.utf8)) as? [String: Any] else { throw ContentError.invalid("Ожидался JSON-объект") }
        return o
    }
    static func str(_ o: [String: Any], _ key: String) -> String? { o[key] as? String }
    static func bool(_ o: [String: Any], _ key: String) -> Bool { o[key] as? Bool ?? false }
    static func arr(_ o: [String: Any], _ key: String) -> [Any] { o[key] as? [Any] ?? [] }
    static func strings(_ o: [String: Any], _ key: String) -> [String] { arr(o, key).compactMap { $0 as? String } }

}
