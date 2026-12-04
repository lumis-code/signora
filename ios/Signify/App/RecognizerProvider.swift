import Foundation
import Recognition
import RecognitionAPI
import SignifyCore

/// ЕДИНСТВЕННОЕ место, где выбирается распознаватель жестов (как RecognizerProvider на Android).
///
/// С 2026-12-04 на iOS подключён настоящий распознаватель Алихана (MediaPipe + модель алфавита),
/// как на Android. Жесты, которых модель не знает, остаются тренировкой («Я потренировался», 5 XP).
/// Модель alphabet_v2 (Bukva) — только для тестов, в релиз не идёт.
enum RecognizerProvider {
    static let signsFile = "signs.csv"
    static let labelsFile = "alphabet_v2.labels.json"

    /// ОТКАТ ОДНОЙ СТРОКОЙ: false — снова заглушка, проверка ИИ выключена (камера = тренировка).
    static let useRealRecognizer = true

    static func create() -> SignRecognizer {
        guard useRealRecognizer, let csv = Bundle.main.url(forResource: "signs", withExtension: "csv") else {
            return FakeSignRecognizer()
        }
        return MediaPipeSignRecognizer(signsCsv: csv)
    }

    /// Включена ли проверка жестов ИИ. С заглушкой выключена.
    static func aiCheckEnabled(_ recognizer: SignRecognizer) -> Bool { !(recognizer is FakeSignRecognizer) }

    /// Жесты, которые знает модель (по signs.csv и labels.json, как на Android).
    /// От них зависят состав уроков и открытые уровни. Не зависит от того, включена ли проверка ИИ.
    static func coverage(resources: URL) -> Set<String> {
        guard let csv = try? String(contentsOf: resources.appendingPathComponent(signsFile), encoding: .utf8),
              let labels = try? String(contentsOf: resources.appendingPathComponent(labelsFile), encoding: .utf8) else { return [] }
        return Set(RecognitionCoverage.compute(signsCsv: csv, labelsJson: labels).keys)
    }
}
