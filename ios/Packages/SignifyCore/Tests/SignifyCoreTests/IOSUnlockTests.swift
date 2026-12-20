import XCTest
@testable import SignifyCore

/// Решение Ассема 2026-12-03: на iOS уроки собираются по жестам, которые знает модель алфавита
/// (как на Android), хотя проверка ИИ пока выключена. Значит, все 11 уровней главы 1 открыты.
final class IOSUnlockTests: XCTestCase {
    func testModelCoverageOpensAllAlphabetLevels() throws {
        let coverage = Set(RecognitionCoverage.compute(signsCsv: try Repo.text("content/signs.csv"),
                                                       labelsJson: try Repo.text("recognition/src/main/assets/models/alphabet_v2.labels.json")).keys)
        let library = ContentLibrary(source: Repo.source, recognizable: { coverage })
        let course = try XCTUnwrap(library.course(language: "rsl"))
        let levels = course.modules.flatMap(\.lessons).filter { !$0.letters.isEmpty }.map(\.id)
        XCTAssertEqual(levels.count, 11, "в главе 1 должно быть 11 уровней")
        let available = library.availableLessonIds(language: "rsl")
        XCTAssertEqual(levels.filter { !available.contains($0) }, [], "все уровни алфавита открыты")
        for id in levels {
            let lesson = try XCTUnwrap(library.lesson(id: id), id)
            XCTAssertTrue(lesson.exercises.contains { $0.isPractice }, "в \(id) есть задание с камерой")
        }
        // Без покрытия (старое поведение заглушки) открыт был бы только первый уровень.
        let bare = ContentLibrary(source: Repo.source).availableLessonIds(language: "rsl")
        XCTAssertLessThan(levels.filter { bare.contains($0) }.count, 11)
    }

    /// Камера без ИИ: «Я потренировался» засчитывается без проверки и даёт 5 XP, ошибкой не считается.
    func testPracticedWithoutAiIsUnchecked() throws {
        let coverage = Set(RecognitionCoverage.compute(signsCsv: try Repo.text("content/signs.csv"),
                                                       labelsJson: try Repo.text("recognition/src/main/assets/models/alphabet_v2.labels.json")).keys)
        let library = ContentLibrary(source: Repo.source, recognizable: { coverage })
        let id = try XCTUnwrap(library.course(language: "rsl")?.modules.flatMap(\.lessons).last { !$0.letters.isEmpty }?.id)
        let practice = try XCTUnwrap(library.lesson(id: id)?.exercises.first { $0.isPractice })
        let grade = Grader.grade(practice, .practiced)
        XCTAssertTrue(grade.correct)
        XCTAssertTrue(grade.unchecked)
        XCTAssertEqual(XpRules.forAnswer(practice, grade, attemptNumber: 1), 5)
    }
}
