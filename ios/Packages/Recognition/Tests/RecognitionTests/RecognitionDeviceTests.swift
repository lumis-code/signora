import CoreVideo
import RecognitionAPI
import RecognitionCore
import XCTest
@testable import Recognition

// Проверки на симуляторе iOS (macOS-сборщик в Actions): TFLite и MediaPipe реально загружаются и работают.

final class RecognitionDeviceTests: XCTestCase {
    private func labels() throws -> ModelLabels {
        try ModelLabels.parse(Data(contentsOf: try XCTUnwrap(RecognitionModels.url("alphabet_v2.labels.json"))))
    }

    /// TFLite на iOS даёт те же вероятности, что LiteRT в Python (ios/tools/make-model-golden.py).
    func testTfliteMatchesPythonOnParityWindows() throws {
        let labels = try labels()
        let model = try XCTUnwrap(RecognitionModels.url("alphabet_v2.tflite"))
        let classifier = try TfliteClassifier(modelURL: model, frames: labels.frames, numClasses: labels.classes.count)

        let golden = try JSONSerialization.jsonObject(with: Data(contentsOf: try XCTUnwrap(
            Bundle.module.url(forResource: "model_golden_alphabet_v2", withExtension: "json")))) as! [String: Any]
        XCTAssertEqual(golden["classes"] as? [String], labels.classes)
        let goldenCases = golden["cases"] as! [[String: Any]]

        let parityURL = URL(fileURLWithPath: #filePath).deletingLastPathComponent()
            .appendingPathComponent("../../../../../recognition/src/test/resources/parity_v1.json").standardized
        let parity = try JSONSerialization.jsonObject(with: Data(contentsOf: parityURL)) as! [String: Any]
        let cases = parity["cases"] as! [[String: Any]]
        XCTAssertEqual(cases.count, goldenCases.count)

        var worst: Float = 0
        for (c, g) in zip(cases, goldenCases) {
            let x = (c["expected"] as! [[Double]]).map { $0.map(Float.init) }
            let probs = classifier.predict(Sequences.resample(x, frames: labels.frames))
            let want = (g["probs"] as! [Double]).map(Float.init)
            XCTAssertEqual(probs.count, 34)
            for (a, b) in zip(probs, want) { worst = max(worst, abs(a - b)) }
            XCTAssertEqual(argmax(probs), argmax(want), "\(c["name"]!)")
        }
        print("TFLite iOS vs Python: худшая разница \(worst)")
        XCTAssertLessThan(worst, 1e-3)
    }

    /// MediaPipe загружает обе модели и обрабатывает кадр (пустой кадр: рук нет).
    func testMediaPipeRunsOnBlankFrame() throws {
        let detector = try LandmarkDetector(handModel: try XCTUnwrap(RecognitionModels.url("hand_landmarker.task")),
                                            poseModel: try XCTUnwrap(RecognitionModels.url("pose_landmarker_full.task")))
        var pb: CVPixelBuffer?
        let attrs = [kCVPixelBufferIOSurfacePropertiesKey: [:]] as CFDictionary
        XCTAssertEqual(CVPixelBufferCreate(nil, 480, 640, kCVPixelFormatType_32BGRA, attrs, &pb), kCVReturnSuccess)
        let buffer = try XCTUnwrap(pb)
        CVPixelBufferLockBaseAddress(buffer, [])
        memset(CVPixelBufferGetBaseAddress(buffer), 0x80, CVPixelBufferGetDataSize(buffer))
        CVPixelBufferUnlockBaseAddress(buffer, [])
        for i in 0..<3 {
            let d = try detector.detect(buffer, rotationDegrees: 0, timestampMs: Int64(i * 33))
            XCTAssertTrue(d.frame.hands.isEmpty)
            XCTAssertEqual(d.aspect, 0.75, accuracy: 1e-9)
        }
        XCTAssertEqual(try detector.detect(buffer, rotationDegrees: 90, timestampMs: 200).aspect, 640.0 / 480.0, accuracy: 1e-9)
    }

    /// TFLite words_v1 на iOS даёт те же вероятности, что Python, на окнах слов (recognition/src/test/resources/parity_words_v1.json,
    /// делает ios/tools/make-words-parity.py): для окна и для его зеркала, и тот же самый вероятный класс.
    func testWordsModelMatchesPython() throws {
        let labels = try ModelLabels.parse(Data(contentsOf: try XCTUnwrap(RecognitionModels.url(SignModels.labelsFile(SignModels.words)))))
        let classifier = try TfliteClassifier(modelURL: try XCTUnwrap(RecognitionModels.url(SignModels.modelFile(SignModels.words))),
                                              frames: labels.frames, numClasses: labels.classes.count)
        let url = URL(fileURLWithPath: #filePath).deletingLastPathComponent()
            .appendingPathComponent("../../../../../recognition/src/test/resources/parity_words_v1.json").standardized
        let fixture = try JSONSerialization.jsonObject(with: Data(contentsOf: url)) as! [String: Any]
        XCTAssertEqual(fixture["classes"] as? [String], labels.classes)
        var worst: Float = 0
        for c in fixture["cases"] as! [[String: Any]] {
            let x = (c["expected"] as! [[Double]]).map { $0.map(Float.init) }
            let window = Sequences.resample(x, frames: labels.frames)
            for (input, key) in [(window, "probs"), (window.map(Sequences.mirror), "mirrored")] {
                let got = classifier.predict(input)
                let want = (c[key] as! [Double]).map(Float.init)
                XCTAssertEqual(got.count, labels.classes.count)
                for (a, b) in zip(got, want) { worst = max(worst, abs(a - b)) }
                XCTAssertEqual(argmax(got), argmax(want), "\(c["name"]!) \(key)")
            }
        }
        print("TFLite words_v1 iOS vs Python: худшая разница \(worst)")
        XCTAssertLessThan(worst, 1e-3)
    }

    /// Буква — модель букв, слово главы 2 — модель слов; жест, которого модели не знают, — тренировка (как на Android).
    func testRecognizerPicksModelForLettersAndWords() throws {
        let csv = URL(fileURLWithPath: #filePath).deletingLastPathComponent()
            .appendingPathComponent("../../../../../content/signs.csv").standardized
        let r = MediaPipeSignRecognizer(signsCsv: csv)
        XCTAssertEqual(r.model(for: "letter_a"), SignModels.alphabet)
        XCTAssertEqual(r.model(for: "letter_ya"), SignModels.alphabet)
        XCTAssertEqual(r.model(for: "pron_ya"), SignModels.words)
        XCTAssertEqual(r.model(for: "greet_privet"), SignModels.words)
        XCTAssertTrue(r.knows("letter_a"))
        XCTAssertFalse(r.knows("word_not_in_model"), "нет в моделях -> тренировка без проверки")
    }
}
