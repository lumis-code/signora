// Порт domain/model/LevelLesson.kt: урок уровня алфавита — ОДИН урок на три буквы, пять этапов.
// Материал не выдумывается: берётся только из настоящих уроков (content/lessons).

public enum LessonStage: String, CaseIterable, Equatable, Hashable, Sendable {
    // Уровень алфавита.
    case learn = "LEARN", recognize = "RECOGNIZE", practice = "PRACTICE", review = "REVIEW"
    // Глава из слов: без номеров этапов на экране.
    case wordsLearn = "WORDS_LEARN", wordsRecognize = "WORDS_RECOGNIZE", wordsMatch = "WORDS_MATCH",
         wordsPractice = "WORDS_PRACTICE", wordsReview = "WORDS_REVIEW"

    public var number: Int {
        switch self { case .learn: 1; case .recognize: 2; case .practice: 3; case .review: 4; default: 0 }
    }
    /// Сколько этапов в этом виде урока (последний — экран итога).
    public var total: Int {
        switch self { case .learn, .recognize, .practice, .review: 5; default: 0 }
    }
    /// Порядок заданий этапа перемешивается на каждой попытке.
    public var shuffled: Bool {
        switch self { case .recognize, .review, .wordsRecognize, .wordsMatch, .wordsReview: true; default: false }
    }
}

/// Буква уровня. Ресурсы буквы проверяются независимо.
public struct LetterInfo: Equatable, Hashable, Sendable {
    public var char: String
    public var signId: String
    /// Есть настоящий урок с этим жестом.
    public var hasMaterial: Bool
    /// Жест проверяет распознаватель (ИИ).
    public var recognizable: Bool
    /// Есть обучающее видео (не заглушка).
    public var hasVideo: Bool
    public var available: Bool { hasMaterial || recognizable }

    public init(char: String, signId: String, hasMaterial: Bool, recognizable: Bool = false, hasVideo: Bool = false) {
        self.char = char; self.signId = signId; self.hasMaterial = hasMaterial; self.recognizable = recognizable; self.hasVideo = hasVideo
    }
}

/// Уровень из букв внутри урока: номер (с 1) и буквы.
public struct LevelInfo: Equatable, Sendable {
    public var number: Int
    public var letters: [LetterInfo]
    public var withMaterial: [LetterInfo] { letters.filter(\.hasMaterial) }
    public var withoutMaterial: [LetterInfo] { letters.filter { !$0.hasMaterial } }
    public var available: [LetterInfo] { letters.filter(\.available) }
    public init(number: Int, letters: [LetterInfo]) { self.number = number; self.letters = letters }
}

/// Учебный материал одного жеста из настоящих уроков.
public struct LetterMaterial: Equatable, Sendable {
    public var signId: String
    public var video: String
    public var explanation: String?
    public var hint: String?
    public var question: Exercise.Recognize?
}

public enum LetterMaterials {
    public static let placeholder = "placeholder"

    /// Собрать материал по жестам из настоящих уроков. Демо-уроки не учитываются.
    /// Возвращает словарь и порядок ключей (как LinkedHashMap в Kotlin).
    public static func index(_ realLessons: [Lesson]) -> [String: LetterMaterial] {
        var out = [String: LetterMaterial]()
        for lesson in realLessons where !lesson.mock {
            for ex in lesson.exercises {
                let ids = ex.signIds
                guard ids.count == 1 else { continue }
                let signId = ids[0]
                var m = out[signId] ?? LetterMaterial(signId: signId, video: placeholder, explanation: nil, hint: nil, question: nil)
                switch ex {
                case .watchLearn(let e):
                    m.video = better(m.video, e.video); m.explanation = m.explanation ?? e.explanation
                case .recognize(let e):
                    m.video = better(m.video, e.video); m.explanation = m.explanation ?? e.explanation; m.question = m.question ?? e
                case .practice(let e):
                    m.video = better(m.video, e.video); m.hint = m.hint ?? e.hint
                case .recall(let e):
                    m.video = better(m.video, e.video)
                default: break
                }
                out[signId] = m
            }
        }
        return out
    }

    /// Настоящее видео важнее заглушки.
    private static func better(_ current: String, _ candidate: String) -> String { current == placeholder ? candidate : current }
}

public enum LevelLessonBuilder {
    /// Букв в «Быстром раунде».
    public static let quickRoundSize = 4
    /// Вариантов ответа в «Что означает этот жест?» и «Найди жест».
    public static let options = 3

    /// Собрать урок уровня. nil — ни одну букву уровня нельзя учить («материал готовится»).
    public static func build(level: LessonRef, number: Int, language: String, materials: [String: LetterMaterial],
                             recognizable: Set<String> = [], previous: [LetterRef] = []) -> Lesson? {
        if level.letters.isEmpty { return nil }
        let infos = level.letters.map { l -> LetterInfo in
            let m = materials[l.signId]
            return LetterInfo(char: l.char, signId: l.signId, hasMaterial: m != nil, recognizable: recognizable.contains(l.signId),
                              hasVideo: m != nil && m!.video != LetterMaterials.placeholder)
        }
        if !infos.contains(where: \.available) { return nil }
        var exercises = [Exercise]()
        var stages = [LessonStage]()
        func add(_ e: Exercise, _ s: LessonStage) { exercises.append(e); stages.append(s) }

        // 1. Знакомство: все буквы уровня по порядку.
        add(.letterIntro(.init(cards: zip(level.letters, infos).map { l, info in
            let m = materials[l.signId]
            return IntroCard(char: l.char, signId: l.signId, available: info.available,
                             video: info.hasVideo ? m?.video : nil, explanation: m?.explanation)
        })), .learn)

        // Буквы, которые ученик уже знает: этого уровня и прошлых.
        let known = infos.filter(\.available)
        let before = previous.filter { materials[$0.signId] != nil || recognizable.contains($0.signId) }
            .map { LetterInfo(char: $0.char, signId: $0.signId, hasMaterial: materials[$0.signId] != nil, recognizable: recognizable.contains($0.signId)) }
            .filter { k in !known.contains { $0.char == k.char } }
            .distinct { $0.char }
        let pool = known + before.rotated(by: number)
        let games = pool.count >= 2

        // 2. Различаем.
        let questions: [Exercise.Recognize] = games
            ? known.map { recognize($0, pool, materials) }
            : infos.filter(\.hasMaterial).compactMap { question($0, infos, materials) }
        questions.forEach { add(.recognize($0), .recognize) }
        if games { known.rotated(by: number).prefix(2).forEach { add(.chooseSign(chooseSign($0, pool, materials)), .recognize) } }

        // 3. Камера: каждая буква по очереди.
        for (l, info) in zip(level.letters, infos) {
            let m = materials[l.signId]
            add(info.available
                ? .practice(.init(signId: l.signId, video: m?.video ?? LetterMaterials.placeholder, hint: m?.hint, explanation: nil, target: l.char))
                : .materialPending(.init(char: l.char, signId: l.signId)),
                .practice)
        }

        // 4. Повторение.
        if games {
            if known.count >= 2 {
                add(.matchPairs(.init(pairs: known.map { MatchPair(itemId: $0.signId, signId: $0.signId, word: $0.char, video: video($0, materials)) },
                                      words: known.map(\.char))), .review)
            }
            for (i, l) in known.rotated(by: number + 1).prefix(2).enumerated() {
                add(.trueFalse(trueFalse(l, pool, matching: i == 0, offset: number + i, materials)), .review)
            }
            if !before.isEmpty { add(.quickRound(quickRound(Array(before.rotated(by: number).prefix(quickRoundSize)), pool, materials)), .review) }
        } else {
            questions.forEach { add(.recognize($0), .review) }
        }
        return Lesson(id: level.id, title: level.title, language: language, exercises: exercises, mock: false,
                      stages: stages, level: LevelInfo(number: number, letters: infos))
    }

    /// Вопрос «Какая это буква?» для буквы с материалом (когда игр нет).
    public static func question(_ letter: LetterInfo, _ infos: [LetterInfo], _ materials: [String: LetterMaterial]) -> Exercise.Recognize? {
        guard let m = materials[letter.signId] else { return nil }
        let withMaterial = infos.filter(\.hasMaterial).map(\.char).distinctElements()
        let options: [String]
        if withMaterial.count >= 2 {
            options = withMaterial
        } else if let q = m.question {
            let o = q.options.distinctElements()
            guard o.count >= 2, o.contains(letter.char), q.answer == letter.char else { return nil }
            options = o
        } else {
            return nil
        }
        return Exercise.Recognize(signId: letter.signId, video: m.video, options: options, answer: letter.char,
                                  explanation: m.question?.explanation ?? m.explanation)
    }

    private static func video(_ l: LetterInfo, _ materials: [String: LetterMaterial]) -> String {
        materials[l.signId]?.video ?? LetterMaterials.placeholder
    }

    /// Неверные варианты: сначала буквы уровня, потом прошлых уровней.
    private static func wrong(_ l: LetterInfo, _ pool: [LetterInfo], _ count: Int) -> [LetterInfo] {
        Array(pool.filter { $0.char != l.char }.prefix(count))
    }

    private static func recognize(_ l: LetterInfo, _ pool: [LetterInfo], _ materials: [String: LetterMaterial]) -> Exercise.Recognize {
        let m = materials[l.signId]
        return Exercise.Recognize(signId: l.signId, video: video(l, materials), options: ([l] + wrong(l, pool, options - 1)).map(\.char),
                                  answer: l.char, explanation: m?.question?.explanation ?? m?.explanation)
    }

    private static func chooseSign(_ l: LetterInfo, _ pool: [LetterInfo], _ materials: [String: LetterMaterial]) -> Exercise.ChooseSign {
        Exercise.ChooseSign(prompt: l.char, options: ([l] + wrong(l, pool, options - 1)).map { SignOption(signId: $0.signId, video: video($0, materials)) },
                            answerSignId: l.signId, explanation: nil)
    }

    private static func trueFalse(_ l: LetterInfo, _ pool: [LetterInfo], matching: Bool, offset: Int, _ materials: [String: LetterMaterial]) -> Exercise.TrueFalse {
        let others = pool.filter { $0.char != l.char }.map(\.char)
        return Exercise.TrueFalse(itemId: l.signId, signId: l.signId, video: video(l, materials), answer: l.char,
                                  shown: matching || others.isEmpty ? l.char : others[offset % others.count], alternatives: others)
    }

    /// «Быстрый раунд»: на каждую букву — она и одна другая знакомая.
    private static func quickRound(_ letters: [LetterInfo], _ pool: [LetterInfo], _ materials: [String: LetterMaterial]) -> Exercise.QuickRound {
        Exercise.QuickRound(items: letters.enumerated().map { i, l in
            let others = pool.filter { $0.char != l.char }
            let other = others.at((i + 1) % max(others.count, 1))
            return QuickItem(itemId: l.signId, signId: l.signId, video: video(l, materials), options: [l.char] + (other.map { [$0.char] } ?? []), answer: l.char)
        })
    }

    /// Буквы уровней главы до этого уровня.
    public static func previousLetters(course: Course, lessonId: String) -> [LetterRef] {
        guard let module = course.modules.first(where: { m in m.lessons.contains { $0.id == lessonId } }) else { return [] }
        return module.lessons.prefix { $0.id != lessonId }.flatMap(\.letters)
    }

    /// Найти уровень алфавита и его номер (с 1) по id урока.
    public static func findLevel(course: Course, lessonId: String) -> (LessonRef, Int)? {
        for module in course.modules {
            let letterLevels = module.lessons.filter { !$0.letters.isEmpty }
            if let i = letterLevels.firstIndex(where: { $0.id == lessonId }) { return (letterLevels[i], i + 1) }
        }
        return nil
    }

    /// id старых уроков отдельных букв этого уровня (кроме id самого уровня).
    public static func legacyIds(_ level: LessonRef) -> Set<String> {
        Set(level.letters.map(\.legacyLessonId).filter { !$0.isEmpty && $0 != level.id })
    }
}
