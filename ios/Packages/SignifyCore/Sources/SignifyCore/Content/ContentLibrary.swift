import Foundation

// Порт data/content/ContentRepository.kt (AssetContentRepository) без Android.
// Откуда берётся контент — решает ContentSource: в приложении это папки внутри бандла,
// в тестах — папки репозитория (content/lessons, content/vocabulary, app/src/main/assets/mock).
// Настоящий урок с тем же id всегда важнее демо.

/// Файлы контента. Пути относительные: "lessons/alphabet-01.json", "mock/course-rsl.json".
public protocol ContentSource: Sendable {
    /// Имена .json-файлов папки без расширения.
    func list(_ dir: String) -> [String]
    func read(_ path: String) -> String?
}

/// Контент из папок на диске. Каждая логическая папка ("lessons", "vocabulary", "mock") — свой URL.
public struct DirectoryContentSource: ContentSource {
    public let roots: [String: URL]
    public init(roots: [String: URL]) { self.roots = roots }

    /// Папки внутри бандла приложения (так их кладёт сборка, см. ios/project.yml).
    public init(bundleResources: URL) {
        roots = ["lessons": bundleResources.appendingPathComponent("lessons"),
                 "vocabulary": bundleResources.appendingPathComponent("vocabulary"),
                 "mock": bundleResources.appendingPathComponent("mock")]
    }

    private func resolve(_ path: String) -> URL? {
        let parts = path.split(separator: "/", maxSplits: 1).map(String.init)
        guard let root = roots[parts[0]] else { return nil }
        return parts.count > 1 ? root.appendingPathComponent(parts[1]) : root
    }

    public func list(_ dir: String) -> [String] {
        guard let url = resolve(dir), let names = try? FileManager.default.contentsOfDirectory(atPath: url.path) else { return [] }
        return names.filter { $0.hasSuffix(".json") }.map { String($0.dropLast(5)) }.sorted()
    }

    public func read(_ path: String) -> String? {
        guard let url = resolve(path) else { return nil }
        return try? String(contentsOf: url, encoding: .utf8)
    }
}

/// Курс, уроки и словари. Всё читается лениво и кэшируется. Не потокобезопасен: держите в одном акторе.
public final class ContentLibrary {
    public static let realDir = "lessons"
    public static let vocabDir = "vocabulary"
    public static let mockDir = "mock"

    private let source: ContentSource
    /// Жесты, которые реально проверяет распознаватель (ИИ).
    private let recognizable: () -> Set<String>
    private var courseCache = [String: Course?]()
    private var lessonCache = [String: Lesson?]()
    private var vocabularyCache: [VocabularyChapter]?
    private var materialCache: [String: LetterMaterial]?

    public init(source: ContentSource, recognizable: @escaping () -> Set<String> = { [] }) {
        self.source = source
        self.recognizable = recognizable
    }

    public func course(language: String) -> Course? {
        if let c = courseCache[language] { return c }
        let c = source.read("\(Self.mockDir)/course-\(language).json").flatMap { try? ContentParser.parseCourse($0) }
        courseCache[language] = c
        return c
    }

    /// id уроков, которые можно пройти.
    public func availableLessonIds(language: String) -> Set<String> {
        let files = Set(source.list(Self.realDir) + source.list("\(Self.mockDir)/lessons"))
        // Уровни алфавита: можно пройти, если хотя бы у одной буквы есть материал или её проверяет распознаватель.
        let signs = materialSignIds().union(recognizableSignIds())
        let levels = (course(language: language)?.modules ?? []).flatMap(\.lessons)
            .filter { l in !l.letters.isEmpty && l.letters.contains { signs.contains($0.signId) } }.map(\.id)
        return files.union(levels).union(textLessonIds())
    }

    /// Урок: уровень алфавита собирается из материала, уровень главы слов — из словаря, остальное — из файла.
    public func lesson(id: String) -> Lesson? {
        if let course = course(language: "rsl"), let (level, number) = LevelLessonBuilder.findLevel(course: course, lessonId: id) {
            return LevelLessonBuilder.build(level: level, number: number, language: course.language, materials: materials(),
                                            recognizable: recognizableSignIds(),
                                            previous: LevelLessonBuilder.previousLetters(course: course, lessonId: id))
        }
        if let v = vocabularies().first(where: { v in v.levels.contains { $0.id == id } }) {
            return VocabularyLessonBuilder.build(chapter: v, levelId: id, recognizable: recognizableSignIds())
        }
        return file(id)
    }

    /// Словари глав из слов. Битый файл пропускаем.
    public func vocabularies() -> [VocabularyChapter] {
        if let v = vocabularyCache { return v }
        let v = source.list(Self.vocabDir).compactMap { name in source.read("\(Self.vocabDir)/\(name).json").flatMap { try? VocabularyParser.parse($0) } }
        vocabularyCache = v
        return v
    }

    public func textLessonIds() -> Set<String> { Set(vocabularies().flatMap { $0.levels.map(\.id) }) }

    private func file(_ id: String) -> Lesson? {
        if let l = lessonCache[id] { return l }
        let text = source.read("\(Self.realDir)/\(id).json") ?? source.read("\(Self.mockDir)/lessons/\(id).json")
        let l = text.flatMap { try? ContentParser.parseLesson($0) }
        lessonCache[id] = l
        return l
    }

    /// Материал по жестам из настоящих уроков (content/lessons).
    public func materials() -> [String: LetterMaterial] {
        if let m = materialCache { return m }
        let real = realLessonIds().sorted().compactMap { id in source.read("\(Self.realDir)/\(id).json").flatMap { try? ContentParser.parseLesson($0) } }
        let m = LetterMaterials.index(real)
        materialCache = m
        return m
    }

    public func materialSignIds() -> Set<String> { Set(materials().keys) }
    public func recognizableSignIds() -> Set<String> { recognizable() }
    public func videoSignIds() -> Set<String> { Set(materials().filter { $0.value.video != LetterMaterials.placeholder }.keys) }
    public func realLessonIds() -> Set<String> { Set(source.list(Self.realDir)) }
}
