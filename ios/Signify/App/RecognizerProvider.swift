import Foundation
import RecognitionAPI
import SignifyCore

/// ЕДИНСТВЕННОЕ место, где выбирается распознаватель жестов (как RecognizerProvider на Android).
///
/// Сейчас на iOS настоящего распознавателя НЕТ (зона Алихана, ios/Packages/Recognition).
/// Стоит FakeSignRecognizer, и приложение НЕ включает проверку ИИ ни для одного жеста:
/// камера — тренировка без ИИ. Когда Алихан добавит MediaPipeSignRecognizer,
/// здесь меняется одна строка, а покрытие считается по signs.csv и labels.json модели.
enum RecognizerProvider {
    static let signsFile = "signs.csv"
    static let labelsFile = "alphabet_v2.labels.json"

    static func create() -> SignRecognizer { FakeSignRecognizer() }

    /// Жесты, которые распознаватель реально проверяет. У заглушки — ни одного.
    static func coverage(recognizer: SignRecognizer, resources: URL) -> Set<String> {
        guard !(recognizer is FakeSignRecognizer) else { return [] }
        guard let csv = try? String(contentsOf: resources.appendingPathComponent(signsFile), encoding: .utf8),
              let labels = try? String(contentsOf: resources.appendingPathComponent(labelsFile), encoding: .utf8) else { return [] }
        return Set(RecognitionCoverage.compute(signsCsv: csv, labelsJson: labels).keys)
    }
}
