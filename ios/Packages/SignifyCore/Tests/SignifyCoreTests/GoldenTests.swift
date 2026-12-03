import Foundation
import XCTest
@testable import SignifyCore

/// Сверка с Android: эталоны посчитал настоящий Kotlin-код (ios/tools/make-golden.sh).
final class GoldenTests: XCTestCase {
    private func library(recognizable: Set<String>) -> ContentLibrary {
        ContentLibrary(source: Repo.source, recognizable: { recognizable })
    }

    private func coverage() throws -> Set<String> {
        Set(RecognitionCoverage.compute(signsCsv: try Repo.text("content/signs.csv"),
                                        labelsJson: try Repo.text("recognition/src/main/assets/models/alphabet_v2.labels.json")).keys)
    }

    func testKotlinRandom() throws {
        let g = try Repo.golden("random.json")
        for (seedText, v) in g.object {
            var r = KotlinRandom(seed: Int64(seedText)!)
            let ints = (0..<10).map { _ in J.int(Int64(r.nextInt())) }
            XCTAssertEqual(J.arr(ints), v["ints"], "nextInt() seed \(seedText)")
            var bounded = [J]()
            for n in [1, 2, 3, 5, 7, 8, 10, 33, 100, 1000, 1 << 20, Int(Int32.max)] { for _ in 0..<3 { bounded.append(num(r.nextInt(n))) } }
            XCTAssertEqual(J.arr(bounded), v["bounded"], "nextInt(n) seed \(seedText)")
            XCTAssertEqual(J.arr(Array(0..<12).kotlinShuffled(&r).map(num)), v["shuffled"], "shuffled seed \(seedText)")
        }
    }

    func testCoverageAndMaterials() throws {
        let g = try Repo.golden("lessons.json")
        let cov = RecognitionCoverage.compute(signsCsv: try Repo.text("content/signs.csv"),
                                              labelsJson: try Repo.text("recognition/src/main/assets/models/alphabet_v2.labels.json"))
        XCTAssertEqual(J.obj(cov.mapValues(J.str)), g["coverage"])
        XCTAssertEqual(arr(library(recognizable: []).materialSignIds().sorted()), g["materialSignIds"])
    }

    func testLessonsBuiltAndShuffledLikeAndroid() throws {
        let g = try Repo.golden("lessons.json")
        for (name, rec) in [("none", Set<String>()), ("model", try coverage())] {
            let lib = library(recognizable: rec)
            let expected = g[name].object
            let course = lib.course(language: "rsl")!
            let ids = (course.modules.flatMap(\.lessons).map(\.id) + lib.vocabularies().flatMap { $0.levels.map(\.id) }).distinctElements()
            let built = ids.filter { lib.lesson(id: $0) != nil }
            XCTAssertEqual(built, Array(expected.keys).sorted { a, b in ids.firstIndex(of: a)! < ids.firstIndex(of: b)! }, "какие уроки собираются (\(name))")
            for id in built {
                let lesson = lib.lesson(id: id)!
                assertSame(expected[id]!["built"], enc(lesson), "\(name)/\(id)")
                for (seed, prepared) in expected[id]!["prepared"].object {
                    assertSame(prepared, enc(AttemptOrder.prepare(lesson, seed: Int64(seed)!)), "\(name)/\(id) seed \(seed)")
                }
            }
        }
    }

    func testSessionsLikeAndroid() throws {
        let g = try Repo.golden("sessions.json")
        let lib = library(recognizable: try coverage())
        var checked = 0
        for (id, runs) in g.object where !id.hasSuffix("~review") {
            let lesson = try XCTUnwrap(lib.lesson(id: id), id)
            for (key, expected) in runs.object {
                let parts = key.split(separator: "/")
                assertSame(expected, session(lesson, seed: Int64(parts[0])!, policy: String(parts[1])), "\(id) \(key)")
                checked += 1
            }
        }
        XCTAssertEqual(checked, 17 * 9)
        // Повтор ошибок.
        let base = lib.lesson(id: "alphabet-01")!
        let first = LessonSession(source: base, seed: 5, clock: counter())
        var ignored = [J]()
        playOut(first, "every3", &ignored)
        let review = try XCTUnwrap(first.result().mistakesLesson(base: base))
        assertSame(g["alphabet-01~review"]["5/correct"], session(review, seed: 6, policy: "correct"), "повтор ошибок")
    }
}
