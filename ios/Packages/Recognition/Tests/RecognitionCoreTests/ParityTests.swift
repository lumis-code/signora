import Foundation
import XCTest
@testable import RecognitionCore

/// Swift считает признаки так же, как Python, на котором обучалась модель (и как Android ParityTest).
/// Эталон — файл Алихана recognition/src/test/resources/parity_v1.json, читается из репозитория без копии:
/// настоящие кадры Bukva и трудные искусственные случаи. Расхождение больше 1e-4 = ошибка.
final class ParityTests: XCTestCase {
    static let fixtureURL = URL(fileURLWithPath: #filePath)
        .deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent() // Recognition/
        .deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent() // корень репозитория
        .appendingPathComponent("recognition/src/test/resources/parity_v1.json")

    private func fixture() throws -> [String: Any] {
        let data = try Data(contentsOf: Self.fixtureURL)
        return try XCTUnwrap(JSONSerialization.jsonObject(with: data) as? [String: Any])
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

    func testFormatVersionMatches() throws {
        XCTAssertEqual((try fixture()["format_version"] as? NSNumber)?.intValue, FeatureFormat.version)
    }

    func testFeaturesMatchPython() throws {
        let cases = try XCTUnwrap(try fixture()["cases"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(cases.count, 5, "в эталоне нет случаев")
        var worst: Float = 0
        var checked = 0
        for c in cases {
            let name = c["name"] as! String
            let aspect = (c["aspect"] as! NSNumber).doubleValue
            let frames = (c["frames"] as! [[String: Any]]).map(frame)
            let hands = frames.map { HandAssigner.assign($0, aspect: aspect) }
            let got = FeatureNormalizer.normalize(lefts: hands.map(\.left), rights: hands.map(\.right), poses: frames.map(\.pose), aspect: aspect)
            let expected = (c["expected"] as! [Any]).map(floats)
            XCTAssertEqual(got.count, expected.count, "\(name): число кадров")
            for t in expected.indices {
                for k in 0..<FeatureFormat.dim {
                    let d = abs(expected[t][k] - got[t][k])
                    worst = max(worst, d)
                    if d >= 1e-4 {
                        XCTFail("\(name), кадр \(t), признак \(k): Python \(expected[t][k]), Swift \(got[t][k])")
                        return
                    }
                    checked += 1
                }
            }
        }
        print("Случаев: \(cases.count), чисел сверено: \(checked), наибольшее расхождение с Python: \(worst)")
    }

    func testResampleMatchesNumpy() throws {
        let rs = try XCTUnwrap(try fixture()["resample"] as? [[String: Any]])
        for o in rs {
            let n = (o["n"] as! NSNumber).intValue
            let expected = (o["index"] as! [NSNumber]).map(\.intValue)
            XCTAssertEqual(Sequences.nearestIndex(n: n, frames: (o["frames"] as! NSNumber).intValue), expected, "n = \(n)")
        }
    }

    func testMirrorTwiceIsIdentityAndSwapsHands() {
        var f = (0..<FeatureFormat.dim).map { Float($0) / 100 }
        f[FeatureFormat.flags] = 1; f[FeatureFormat.flags + 1] = 0; f[FeatureFormat.flags + 2] = 1
        let m = Sequences.mirror(f)
        XCTAssertEqual(m[FeatureFormat.flags], 0); XCTAssertEqual(m[FeatureFormat.flags + 1], 1)
        XCTAssertEqual(m[FeatureFormat.leftHand], -f[FeatureFormat.rightHand])
        XCTAssertEqual(m[FeatureFormat.leftHand + 1], f[FeatureFormat.rightHand + 1])
        XCTAssertEqual(Sequences.mirror(m), f)
    }
}
