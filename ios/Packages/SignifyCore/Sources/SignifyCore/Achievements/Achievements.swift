import Foundation

// Порт domain/achievements/Achievements.kt. id достижений стабильны: хранятся в базе, менять нельзя.

public enum AchievementCategory: String, CaseIterable, Sendable { case learning = "LEARNING", consistency = "CONSISTENCY", mastery = "MASTERY", xp = "XP" }

public enum Metric: String, Sendable {
    case lessonsCompleted = "LESSONS_COMPLETED", lettersLearned = "LETTERS_LEARNED", alphabetComplete = "ALPHABET_COMPLETE",
         dailyGoalDays = "DAILY_GOAL_DAYS", bestStreak = "BEST_STREAK", perfectLessons = "PERFECT_LESSONS",
         reviewDays = "REVIEW_DAYS", lessonXp = "LESSON_XP", wordsChapterComplete = "WORDS_CHAPTER_COMPLETE"
}

public struct AchievementDef: Equatable, Sendable {
    public var id: String
    public var category: AchievementCategory
    public var metric: Metric
    /// Цель. Для alphabetComplete берётся из курса.
    public var target: Int
    public var reward: Int
}

public enum AchievementCatalog {
    public static let all: [AchievementDef] = [
        .init(id: "first_steps", category: .learning, metric: .lessonsCompleted, target: 1, reward: 25),
        .init(id: "getting_started", category: .learning, metric: .lessonsCompleted, target: 5, reward: 50),
        .init(id: "dedicated_learner", category: .learning, metric: .lessonsCompleted, target: 10, reward: 75),
        .init(id: "knowledge_seeker", category: .learning, metric: .lessonsCompleted, target: 25, reward: 100),
        .init(id: "learning_enthusiast", category: .learning, metric: .lessonsCompleted, target: 50, reward: 200),
        .init(id: "first_five", category: .learning, metric: .lettersLearned, target: 5, reward: 50),
        .init(id: "alphabet_explorer", category: .learning, metric: .alphabetComplete, target: 33, reward: 200),
        .init(id: "first_words_intro", category: .learning, metric: .wordsChapterComplete, target: 1, reward: 100),

        .init(id: "first_day", category: .consistency, metric: .dailyGoalDays, target: 1, reward: 25),
        .init(id: "streak_3", category: .consistency, metric: .bestStreak, target: 3, reward: 50),
        .init(id: "streak_7", category: .consistency, metric: .bestStreak, target: 7, reward: 100),
        .init(id: "streak_14", category: .consistency, metric: .bestStreak, target: 14, reward: 150),
        .init(id: "streak_30", category: .consistency, metric: .bestStreak, target: 30, reward: 300),

        .init(id: "perfectionist", category: .mastery, metric: .perfectLessons, target: 1, reward: 50),
        .init(id: "consistent_practice", category: .mastery, metric: .reviewDays, target: 5, reward: 75),
        .init(id: "sharp_memory", category: .mastery, metric: .perfectLessons, target: 5, reward: 150),

        .init(id: "xp_100", category: .xp, metric: .lessonXp, target: 100, reward: 25),
        .init(id: "xp_500", category: .xp, metric: .lessonXp, target: 500, reward: 75),
        .init(id: "xp_1000", category: .xp, metric: .lessonXp, target: 1000, reward: 150),
        .init(id: "xp_5000", category: .xp, metric: .lessonXp, target: 5000, reward: 300),
    ]

    public static func byId(_ id: String) -> AchievementDef? { all.first { $0.id == id } }
}

/// Одно прохождение урока из журнала.
public struct RunRecord: Equatable, Sendable {
    public var lessonId: String, language: String, startedAtMs: Int64, finishedAtMs: Int64, xp: Int, correctFirstTry: Int, graded: Int
    public init(lessonId: String, language: String, startedAtMs: Int64, finishedAtMs: Int64, xp: Int, correctFirstTry: Int, graded: Int) {
        self.lessonId = lessonId; self.language = language; self.startedAtMs = startedAtMs; self.finishedAtMs = finishedAtMs
        self.xp = xp; self.correctFirstTry = correctFirstTry; self.graded = graded
    }
}

/// Всё, что нужно для подсчёта прогресса.
public struct AchievementStats: Equatable, Sendable {
    public var lessonsCompleted = 0, lettersLearned = 0, alphabetTotal = 0, dailyGoalDays = 0, bestStreak = 0
    public var perfectLessons = 0, reviewDays = 0, lessonXp = 0
    /// 1 — пройден итоговый уровень главы 2.
    public var wordsChapterDone = 0
    public init() {}
}

public enum AchievementRules {
    /// Изучаемый язык, контент которого сейчас есть.
    public static let language = "rsl"
    public static let reviewSuffix = "~review"
    /// Сколько проверенных заданий нужно, чтобы урок без ошибок считался мастерством.
    public static let minGraded = 3

    public static func stats(runs: [RunRecord], frozenDays: Set<LocalDate>, realLessonIds: Set<String>,
                             verifiedLetters: [String: Set<String>], alphabetTotal: Int, dailyGoalMinutes: Int, zone: TimeZone,
                             aliases: [String: String] = [:], aiVerifiedLetters: Set<String> = []) -> AchievementStats {
        func canon(_ id: String) -> String {
            let base = id.removingSuffix(reviewSuffix)
            let mapped = aliases[base] ?? base
            return id.hasSuffix(reviewSuffix) ? mapped + reviewSuffix : mapped
        }
        let raw = runs.filter { $0.language == language }
        let mine = raw.map { r -> RunRecord in var c = r; c.lessonId = canon(r.lessonId); return c }
        let real = mine.filter { realLessonIds.contains($0.lessonId) && !$0.lessonId.hasSuffix(reviewSuffix) }
        let completed = Set(real.map(\.lessonId))
        let reviews = mine.filter { $0.lessonId.hasSuffix(reviewSuffix) && realLessonIds.contains($0.lessonId.removingSuffix(reviewSuffix)) }
        var minutesByDay = [LocalDate: Int]()
        for r in mine { minutesByDay[day(r.finishedAtMs, zone), default: 0] += max(Int((r.finishedAtMs - r.startedAtMs) / 60_000), 1) }
        let streakDays = Set(mine.map { day($0.finishedAtMs, zone) })
        var s = AchievementStats()
        s.lessonsCompleted = completed.count
        // Буквы — по самим прохождениям (до замены id).
        s.lettersLearned = Set(raw.filter { !$0.lessonId.hasSuffix(reviewSuffix) }.flatMap { verifiedLetters[$0.lessonId] ?? [] }).union(aiVerifiedLetters).count
        s.alphabetTotal = alphabetTotal
        s.dailyGoalDays = minutesByDay.values.filter { dailyGoalMinutes > 0 && $0 >= dailyGoalMinutes }.count
        s.bestStreak = longestStreak(activeDays: streakDays, frozenDays: frozenDays)
        s.perfectLessons = Set(real.filter { $0.graded >= minGraded && $0.correctFirstTry == $0.graded }.map(\.lessonId)).count
        s.reviewDays = Set(reviews.map { day($0.finishedAtMs, zone) }).count
        s.lessonXp = mine.reduce(0) { $0 + $1.xp }
        s.wordsChapterDone = mine.contains { $0.lessonId == ChapterGate.wordsFinalLevel } ? 1 : 0
        return s
    }

    /// Цель достижения (у «Алфавита» — из курса).
    public static func target(_ def: AchievementDef, _ stats: AchievementStats) -> Int {
        def.metric == .alphabetComplete && stats.alphabetTotal > 0 ? stats.alphabetTotal : def.target
    }

    /// Текущий прогресс, не больше цели.
    public static func progress(_ def: AchievementDef, _ stats: AchievementStats) -> Int {
        let value: Int
        switch def.metric {
        case .lessonsCompleted: value = stats.lessonsCompleted
        case .lettersLearned, .alphabetComplete: value = stats.lettersLearned
        case .dailyGoalDays: value = stats.dailyGoalDays
        case .bestStreak: value = stats.bestStreak
        case .perfectLessons: value = stats.perfectLessons
        case .reviewDays: value = stats.reviewDays
        case .lessonXp: value = stats.lessonXp
        case .wordsChapterComplete: value = stats.wordsChapterDone
        }
        return min(value, target(def, stats))
    }

    public static func reached(_ def: AchievementDef, _ stats: AchievementStats) -> Bool { progress(def, stats) >= target(def, stats) }

    /// Какие достижения открыть сейчас (уже открытые не повторяются).
    public static func newlyUnlocked(_ stats: AchievementStats, unlocked: Set<String>) -> [AchievementDef] {
        AchievementCatalog.all.filter { !unlocked.contains($0.id) && reached($0, stats) }
    }

    /// Самая длинная серия: день с заморозкой держит серию, но не прибавляет к ней.
    public static func longestStreak(activeDays: Set<LocalDate>, frozenDays: Set<LocalDate>) -> Int {
        let covered = activeDays.union(frozenDays).sorted()
        var best = 0, current = 0
        var prev: LocalDate?
        for d in covered {
            if prev == nil || d != prev!.plusDays(1) { current = 0 }
            if activeDays.contains(d) { current += 1 }
            best = max(best, current)
            prev = d
        }
        return best
    }

    private static func day(_ ms: Int64, _ zone: TimeZone) -> LocalDate { LocalDate.of(ms: ms, zone: zone) }
}
