import Foundation
import RecognitionAPI
import SignifyCore

/// ЕДИНСТВЕННОЕ место, где выбирается распознаватель жестов (как RecognizerProvider на Android).
///
/// Решение Ассема (2026-12-03): уроки на iOS собираются так же, как на Android с моделью алфавита.
/// Все 11 уровней главы 1 открыты, задания с камерой стоят на своих местах.
/// Но пока у iOS нет настоящего распознавателя (зона Алихана, ios/Packages/Recognition),
/// проверка ИИ ВЫКЛЮЧЕНА: камера работает как тренировка («Я потренировался», 5 XP).
/// Когда Алихан подключит распознаватель, меняется только `create()`, и `aiCheckEnabled` станет true.
enum RecognizerProvider {
    static let signsFile = "signs.csv"
    static let labelsFile = "alphabet_v2.labels.json"

    static func create() -> SignRecognizer { FakeSignRecognizer() }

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
