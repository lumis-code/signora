import Foundation
import XCTest
@testable import SignifyCore

/// Покрытие двух моделей (буквы + слова главы 2), как Android RecognitionCoverageTest
/// («слова главы 2 проверяет модель слов, буквы остаются у модели букв»).
final class RecognitionCoverageTests: XCTestCase {
    private let models = ["alphabet_v2", "words_v1"]

    private func coverage() throws -> [String: String] {
        RecognitionCoverage.computeAll(signsCsv: try Repo.text("content/signs.csv"),
                                       labelsJsons: try models.map { try Repo.text("recognition/src/main/assets/models/\($0).labels.json") })
    }

    func testWordsOfChapter2AreCheckedByWordsModelLettersStayWithAlphabet() throws {
        let cov = try coverage()
        let vocabulary = try XCTUnwrap(JSONSerialization.jsonObject(with: Data(try Repo.text("content/vocabulary/first-words.json").utf8)) as? [String: Any])
        let ids = (vocabulary["words"] as? [[String: Any]] ?? []).compactMap { $0["id"] as? String }
        XCTAssertEqual(ids.count, 15)
        for id in ids { XCTAssertNotNil(cov[id], "слово \(id) без распознавания") }
        XCTAssertEqual(cov["pron_ya"], "я")
        XCTAssertEqual(cov["letter_ya"], "Я", "буква «Я» и слово «я» различаются регистром")
        let letters = RecognitionCoverage.compute(signsCsv: try Repo.text("content/signs.csv"),
                                                  labelsJson: try Repo.text("recognition/src/main/assets/models/alphabet_v2.labels.json"))
        for (id, letter) in letters { XCTAssertEqual(cov[id], letter, id) }
        XCTAssertEqual(cov.count, letters.count + 15)
    }

    func testFirstModelWinsAndBrokenLabelsAreSkipped() {
        let csv = "signId,language,gloss_ru\nx,rsl,А\ny,rsl,Б\n"
        let first = #"{"classes":["А"],"no_event":"no_event"}"#
        let second = #"{"classes":["А","Б"]}"#
        XCTAssertEqual(RecognitionCoverage.computeAll(signsCsv: csv, labelsJsons: [first, second]), ["x": "А", "y": "Б"])
        XCTAssertEqual(RecognitionCoverage.computeAll(signsCsv: csv, labelsJsons: ["не json", first]), ["x": "А"])
        XCTAssertEqual(RecognitionCoverage.computeAll(signsCsv: csv, labelsJsons: []), [:])
    }

    /// С моделью слов в уроках главы 2 есть камера с распознаванием, а не только тренировка.
    func testChapter2LessonsHaveRecognizedCameraTasks() throws {
        let cov = Set(try coverage().keys)
        let library = ContentLibrary(source: Repo.source, recognizable: { cov })
        let lesson = try XCTUnwrap(library.lesson(id: "words-01"))
        let practice = lesson.exercises.filter(\.isPractice)
        XCTAssertFalse(practice.isEmpty, "в words-01 есть задание с камерой")
        for e in practice { XCTAssertTrue(e.signIds.allSatisfy(cov.contains), "жест \(e.signIds) знает модель слов") }
    }
}
