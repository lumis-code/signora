// Порт domain/plan/ChapterGate.kt. Правила открытия глав НЕ менять без согласия Ассема.
// - Глава 2 закрыта, пока не пройден уровень 1 алфавита («А, Б, В»).
// - Внутри главы 2 уровни открываются по очереди.
// - «Продолжить» чередует главы: следующей идёт та, где пройдено меньше (при равенстве — алфавит).

public enum ChapterGate {
    public static let alphabetModule = "alphabet"
    public static let wordsModule = "first-words"
    /// Уровень, после которого открывается глава 2.
    public static let gateLevel = "alphabet-01"
    public static let wordsFirstLevel = "words-01"
    public static let wordsFinalLevel = "words-06"
    /// Множитель XP за первое прохождение первого уровня главы 2.
    public static let firstWordsXpMultiplier = 2

    /// Закрытые уровни главы 2 по прогрессу.
    public static func locked(course: Course, completed: Set<String>) -> Set<String> {
        let words = course.modules.first { $0.id == wordsModule }?.lessons.map(\.id) ?? []
        if words.isEmpty { return [] }
        if !completed.contains(gateLevel) { return Set(words) }
        return Set(words.enumerated().filter { i, id in i > 0 && !completed.contains(words[i - 1]) && !completed.contains(id) }.map(\.element))
    }

    /// Глава 2 только что открылась.
    public static func justUnlocked(completed: Set<String>) -> Bool {
        completed.contains(gateLevel) && !completed.contains(wordsFirstLevel)
    }

    public static func xpMultiplier(lessonId: String) -> Int { lessonId == wordsFirstLevel ? firstWordsXpMultiplier : 1 }

    /// Следующий уровень с чередованием глав 1 и 2.
    public static func interleave(course: Course, available: Set<String>, completed: Set<String>, next: String?) -> String? {
        let alphabet = course.modules.first { $0.id == alphabetModule }?.lessons.map(\.id) ?? []
        let words = course.modules.first { $0.id == wordsModule }?.lessons.map(\.id) ?? []
        if let next, !alphabet.contains(next), !words.contains(next) { return next }
        let nextAlphabet = alphabet.first { available.contains($0) && !completed.contains($0) }
        let nextWords = words.first { available.contains($0) && !completed.contains($0) }
        guard let a = nextAlphabet, let w = nextWords else { return next ?? nextAlphabet ?? nextWords }
        let doneAlphabet = alphabet.filter { completed.contains($0) }.count
        let doneWords = words.filter { completed.contains($0) }.count
        return doneWords < doneAlphabet ? w : a
    }
}
