import Foundation
import SignifyCore

/// Порт ui/lesson/LessonViewModel.kt без UI: прохождение урока, запись попыток и прохождения,
/// XP (с бонусом главы 2 и правилом повтора), достижения, «Повторить ошибки», открытие главы 2.
/// Экран SwiftUI только показывает `state` и вызывает методы. Проверяется тестами на Linux.
public final class LessonFlow {
    public enum State: Equatable {
        case notFound(lessonId: String)
        case playing(Playing)
        case finished(Finished)
    }

    public struct Playing: Equatable {
        public var lesson: Lesson
        public var exercise: Exercise
        /// Номер показа задания: меняется на каждом шаге (сбрасывает состояние экрана).
        public var step: Int
        public var done: Int
        public var total: Int
        public var retryRound: Bool
        /// nil — ждём ответ; иначе ответ проверен, показываем панель.
        public var grade: Grade?
        /// Камера ждёт жест (только Practice с ИИ).
        public var checking: Bool
        /// Подключена ли ИИ-проверка жеста (иначе Practice — тренировка).
        public var aiCheck: Bool
        public var xp: Int
        public var stage: LessonStage?
        public var canRetry: Bool
        public var level: LevelInfo?
    }

    public struct Finished: Equatable {
        public var lesson: Lesson
        public var result: LessonResult
        public var isReview: Bool
        public var award: ReplayXp.Award?
        /// Достижения, открытые этим уроком (плашкой на итоге).
        public var newAchievements: [AchievementDef] = []
        /// Этим прохождением открылась глава 2 (первый раз пройден уровень «А, Б, В»).
        public var chapterUnlocked = false
        public var xpMultiplier = 1
    }

    public private(set) var state: State
    /// Вызывается после каждого изменения состояния и записи в журнал.
    public var onChange: () -> Void = {}

    private let lessonId: String
    private let log: AttemptLog
    private let achievements: AchievementRepository?
    private let aiConnected: Bool
    private let recognizable: Set<String>
    private let seed: Int64
    private let clock: () -> Int64
    private var session: LessonSession?
    private var baseLesson: Lesson?
    private var legacyIds: Set<String> = []
    private var step = 0
    private var checking = false
    /// Распознаватель сообщил, что модель не загрузилась: до конца урока камера — тренировка без ИИ.
    private var aiLost = false
    private var finishedSession: LessonSession?

    public init(lessonId: String, content: ContentLibrary, log: AttemptLog, achievements: AchievementRepository?,
                aiConnected: Bool, seed: Int64 = Int64.random(in: Int64.min...Int64.max),
                clock: @escaping () -> Int64 = { Int64(Date().timeIntervalSince1970 * 1000) }) {
        self.lessonId = lessonId; self.log = log; self.achievements = achievements
        self.aiConnected = aiConnected; self.seed = seed; self.clock = clock
        recognizable = content.recognizableSignIds()
        state = .notFound(lessonId: lessonId)
        guard let lesson = content.lesson(id: lessonId), !lesson.exercises.isEmpty else { return }
        baseLesson = lesson
        if let course = content.course(language: lesson.language), let (level, _) = LevelLessonBuilder.findLevel(course: course, lessonId: lessonId) {
            legacyIds = LevelLessonBuilder.legacyIds(level)
        }
        begin(lesson, seed: seed)
    }

    private func begin(_ lesson: Lesson, seed: Int64) {
        session = LessonSession(source: lesson, seed: seed, clock: clock, onAttempt: { [log] in log.record($0) })
        publish()
    }

    // MARK: ответы

    public func answer(_ answer: Answer) {
        guard let s = session, !s.isFinished, s.lastGrade == nil, let exercise = s.current else { return }
        _ = s.answer(answer)
        // «Посмотри и запомни» не проверяется: сразу дальше. Камера без проверки и без «сам» — тоже.
        var unavailableSkip = false
        if case .practice(let p) = exercise, !p.selfPractice, answer == .skip { unavailableSkip = true }
        if !exercise.graded || unavailableSkip { next() } else { publish() }
    }

    /// Следующее задание. Двойное нажатие ничего не ломает.
    public func next() {
        guard let s = session, !s.isFinished, s.lastGrade != nil else { return }
        s.next()
        step += 1
        if s.isFinished { finish(s) } else { publish() }
    }

    // MARK: камера

    /// «Я готов»: камера ждёт жест (только когда ИИ подключён).
    public func startCheck() {
        guard case .practice = session?.current else { return }
        checking = true
        publish()
    }

    /// Результат распознавателя (сюда Алихан подаёт результат SignRecognizer).
    public func cameraResult(_ result: CheckResult) {
        guard checking else { return }
        checking = false
        answer(.camera(result))
    }

    /// Модель жеста не загрузилась (распознаватель сообщил через SignCheck): проверить жест нечем.
    /// Попытка не записывается, задание и дальше камера в уроке становятся тренировкой без ИИ —
    /// жест не попадёт в «проверено ИИ».
    public func aiUnavailable() {
        guard !aiLost || checking else { return }
        aiLost = true
        checking = false
        publish()
    }

    /// Камера не засчитала жест: попробовать сразу ещё раз.
    public func retryPractice() {
        guard let s = session, s.retryNow() else { return }
        step += 1
        publish()
    }

    /// Тренировка без ИИ-проверки: «Я потренировался».
    public func practiced() { answer(.practiced) }

    public func skipCheck() {
        checking = false
        answer(.skip)
    }

    // MARK: итог

    /// «Повторить ошибки»: короткий урок из заданий с ошибками.
    public func reviewMistakes() {
        guard case .finished(let f) = state, let review = f.result.mistakesLesson(base: f.lesson) else { return }
        if session?.lesson.id == review.id && session?.isFinished == false { return }
        step += 1
        begin(review, seed: seed &+ 1)
    }

    /// Плашки достижений на итоге показаны: на главной их не повторяем.
    public func achievementsShown(_ ids: [String]) { achievements?.markNoticed(ids) }

    private func finish(_ s: LessonSession) {
        if finishedSession === s { return }
        finishedSession = s
        let result = s.result()
        let isReview = s.lesson.id.hasSuffix(LessonResult.reviewSuffix)
        let multiplier = isReview ? 1 : ChapterGate.xpMultiplier(lessonId: result.lessonId)
        var finished = Finished(lesson: isReview ? (baseLesson ?? s.lesson) : s.lesson, result: result, isReview: isReview, award: nil, xpMultiplier: multiplier)
        // Сначала запись прохождения, потом достижения по уже записанным данным.
        let award = log.finishLesson(LessonRun(
            lessonId: result.lessonId, language: result.language, startedAtMs: result.startedAtMs, finishedAtMs: result.finishedAtMs,
            // Бонус x2 действует только на первое прохождение: повтор и так даёт 0.
            xp: result.xp * multiplier, correctFirstTry: result.correctFirstTry, graded: result.graded,
            legacyIds: isReview ? [] : legacyIds))
        finished.award = award
        finished.newAchievements = achievements?.evaluate() ?? []
        finished.chapterUnlocked = !isReview && result.lessonId == ChapterGate.gateLevel && award.kind == .first
        state = .finished(finished)
        onChange()
    }

    private func publish() {
        guard let s = session, let ex = s.current else { return }
        state = .playing(Playing(
            lesson: s.lesson, exercise: ex, step: step, done: s.done, total: s.total, retryRound: s.isRetryRound,
            grade: s.lastGrade, checking: checking,
            aiCheck: aiConnected && !aiLost && ex.signIds.first.map(recognizable.contains) == true,
            xp: s.earnedXp, stage: s.currentStage, canRetry: s.canRetryNow, level: s.lesson.level))
        onChange()
    }
}

extension LessonFlow {
    /// Верный ответ на задание (камера без ИИ — «Я потренировался»).
    /// Нужен для режима просмотра в CI (пройти уровни настоящим движком) и для тестов.
    public static func correctAnswer(_ e: Exercise) -> Answer {
        switch e {
        case .watchLearn, .letterIntro, .wordIntro, .materialPending: return .acknowledge
        case .recognize(let x): return .option(x.answer)
        case .chooseSign(let x): return .sign(x.answerSignId)
        case .recall: return .selfReport(true)
        case .practice(let x): return x.selfPractice ? .practiced : .skip
        case .matchPairs, .quickRound: return .items(wrongItemIds: [])
        case .trueFalse(let x): return .yesNo(x.isMatch)
        case .conversation: return .dialog(mistakes: 0)
        }
    }

    /// Пройти урок до конца верными ответами.
    public static func playThrough(_ flow: LessonFlow) {
        var steps = 0
        while case .playing(let p) = flow.state, steps < 1000 {
            steps += 1
            flow.answer(correctAnswer(p.exercise))
            if case .playing(let q) = flow.state, q.grade != nil { flow.next() }
        }
    }
}
