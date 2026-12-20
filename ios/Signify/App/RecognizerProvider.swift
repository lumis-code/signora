import Foundation
import Recognition
import RecognitionAPI
import RecognitionCore
import SignifyCore

/// ЕДИНСТВЕННОЕ место, где выбирается распознаватель жестов (как RecognizerProvider на Android).
///
/// С 2026-12-04 на iOS подключён настоящий распознаватель Алихана (MediaPipe), как на Android: модель букв
/// и модель слов главы 2 (список — SignModels.all). Жесты, которых модели не знают, остаются тренировкой
/// («Я потренировался», 5 XP). Модели alphabet_v2 (Bukva) и words_v2 (Slovo) только для тестов, в релиз не идут.
enum RecognizerProvider {
    static let signsFile = "signs.csv"
    /// labels.json моделей в бандле приложения, в порядке проверки (как DEFAULT_MODELS на Android).
    static let labelsFiles = SignModels.all.map(SignModels.labelsFile)

    /// ОТКАТ ОДНОЙ СТРОКОЙ: false — снова заглушка, проверка ИИ выключена (камера = тренировка).
    static let useRealRecognizer = true

    static func create() -> SignRecognizer {
        guard useRealRecognizer, let csv = Bundle.main.url(forResource: "signs", withExtension: "csv") else {
            return FakeSignRecognizer()
        }
        return MediaPipeSignRecognizer(signsCsv: csv)
    }

    /// Выгрузить модели из памяти (урок закрыт, приложение в фоне, мало памяти). Следующая проверка загрузит их заново.
    /// У заглушки моделей нет — ничего не делает.
    static func release(_ recognizer: SignRecognizer) {
        (recognizer as? MediaPipeSignRecognizer)?.close()
    }

    /// Включена ли проверка жестов ИИ. С заглушкой выключена.
    static func aiCheckEnabled(_ recognizer: SignRecognizer) -> Bool { !(recognizer is FakeSignRecognizer) }

    /// Жесты, которые знают модели (по signs.csv и labels.json, как на Android): буквы и слова главы 2.
    /// Если класс есть у двух моделей, жест проверяет первая. От покрытия зависят состав уроков и открытые
    /// уровни. Не зависит от того, включена ли проверка ИИ.
    static func coverage(resources: URL) -> Set<String> {
        guard let csv = try? String(contentsOf: resources.appendingPathComponent(signsFile), encoding: .utf8) else { return [] }
        let labels = labelsFiles.compactMap { try? String(contentsOf: resources.appendingPathComponent($0), encoding: .utf8) }
        return Set(RecognitionCoverage.computeAll(signsCsv: csv, labelsJsons: labels).keys)
    }
}
