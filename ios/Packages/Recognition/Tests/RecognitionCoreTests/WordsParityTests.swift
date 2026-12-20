import Foundation
import XCTest
import RecognitionAPI
@testable import RecognitionCore

/// Модель-подделка отдаёт вероятности из Python: сначала для окна, потом для зеркала (как зовёт сессия).
private final class Replay: Classifier {
    let answers: [[Float]]
    var call = 0
    init(_ answers: [[Float]]) { self.answers = answers }
    func predict(_ window: [[Float]]) -> [Float] {
        defer { call += 1 }
        return answers[call % 2]
    }
}

/// Модель слов words_v3 на iOS: тест-вектор recognition/src/test/resources/parity_words_v3.json
/// (делает ios/tools/make-words-parity.py из Python). Окна: настоящие видео Slovo людей, которых модель не видела
/// (сырые точки MediaPipe), и трудные окна: две руки, кисть у края, руки пропадают, нет позы.
/// Здесь, на Linux, — признаки и решение; вероятности TFLite сверяет RecognitionTests на симуляторе.
final class WordsParityTests: XCTestCase {
    private var repoRoot: URL {
        var url = URL(fileURLWithPath: #filePath).deletingLastPathComponent()
        while !FileManager.default.fileExists(atPath: url.appendingPathComponent("content/signs.csv").path) {
            url = url.deletingLastPathComponent()
            precondition(url.path != "/", "не нашёл корень репозитория")
        }
        return url
    }

    private func fixture() throws -> [String: Any] {
        let data = try Data(contentsOf: repoRoot.appendingPathComponent("recognition/src/test/resources/parity_words_v3.json"))
        return try XCTUnwrap(JSONSerialization.jsonObject(with: data) as? [String: Any])
    }

    private func labels() throws -> ModelLabels {
        try ModelLabels.parse(Data(contentsOf: repoRoot.appendingPathComponent("recognition/src/main/assets/models/words_v3.labels.json")))
    }

    private func floats(_ a: Any?) -> [Float] { (a as? [Any] ?? []).map { Float(($0 as! NSNumber).doubleValue) } }
    private func points(_ a: Any?) -> [Float] { (a as? [Any] ?? []).flatMap { floats($0) } }

    private func frame(_ o: [String: Any]) -> RawFrame {
        let hands = (o["hands"] as? [[String: Any]] ?? []).map { h in
            RawHand(points: points(h["points"]), label: h["label"] as! String, score: Float((h["score"] as! NSNumber).doubleValue))
        }
        let pose: [Float]? = (o["pose"] is NSNull || o["pose"] == nil) ? nil : points(o["pose"])
        return RawFrame(hands: hands, pose: pose)
    }

    func testFixtureIsForWordsModel() throws {
        let f = try fixture()
        let l = try labels()
        XCTAssertEqual(f["model"] as? String, SignModels.words)
        XCTAssertEqual((f["format_version"] as? NSNumber)?.intValue, FeatureFormat.version)
        XCTAssertEqual(f["classes"] as? [String], l.classes)
        XCTAssertEqual((f["frames"] as? NSNumber)?.intValue, l.frames)
    }

    /// Swift считает признаки окон слов так же, как Python (расхождение меньше 1e-4).
    func testWordFeaturesMatchPython() throws {
        let cases = try XCTUnwrap(try fixture()["cases"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(cases.count, 5)
        for c in cases {
            let name = c["name"] as! String
            let aspect = (c["aspect"] as! NSNumber).doubleValue
            let frames = (c["frames"] as! [[String: Any]]).map(frame)
            let hands = frames.map { HandAssigner.assign($0, aspect: aspect) }
            let got = FeatureNormalizer.normalize(lefts: hands.map(\.left), rights: hands.map(\.right), poses: frames.map(\.pose), aspect: aspect)
            let expected = (c["expected"] as! [Any]).map(floats)
            XCTAssertEqual(got.count, expected.count, "\(name): число кадров")
            for t in expected.indices {
                for k in 0..<FeatureFormat.dim where abs(expected[t][k] - got[t][k]) >= 1e-4 {
                    XCTFail("\(name), кадр \(t), признак \(k): Python \(expected[t][k]), Swift \(got[t][k])")
                    return
                }
            }
        }
    }

    /// Ответ распознавателя тот же, что в Python: при тех же вероятностях модели (кадр и зеркало)
    /// RecognitionSession с порогом класса из labels.json засчитывает ровно те окна, что засчитал Python.
    func testDecisionMatchesPython() throws {
        let l = try labels()
        let cases = try XCTUnwrap(try fixture()["cases"] as? [[String: Any]])
        var passed = 0
        for c in cases {
            let name = c["name"] as! String
            let probs = floats(c["probs"]), mirrored = floats(c["mirrored"])
            let target = try XCTUnwrap(l.classes.firstIndex(of: c["target"] as! String), name)
            let expected = c["passed"] as! Bool
            let config = l.sessionConfig(SessionConfig(minHandFrames: 1, passStreak: 1, timeoutMs: .max))
            let s = RecognitionSession(targetIndex: target, classes: l.classes, threshold: l.thresholdFor(target),
                                       classifier: Replay([probs, mirrored]), config: config)
            let handFrame = RawFrame(hands: [RawHand(points: [Float](repeating: 0.5, count: 63), label: "Right", score: 1)], pose: nil)
            s.onFrame(timestampMs: 0, frame: handFrame, aspect: 0.75)
            XCTAssertEqual(s.result()?.passed ?? false, expected, name)
            if expected { passed += 1 }
        }
        XCTAssertGreaterThan(passed, 0, "в эталоне есть засчитанное окно")
        XCTAssertLessThan(passed, cases.count, "и есть незасчитанные")
    }
}
