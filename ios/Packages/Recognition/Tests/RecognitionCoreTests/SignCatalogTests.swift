import XCTest
@testable import RecognitionCore

// Перенос recognition/src/test/.../SignCatalogTest.kt (Android).

final class SignCatalogTests: XCTestCase {
    private let labels = try! ModelLabels.parse(Data("""
        {"format_version":1,"feature_dim":204,"frames":32,"resample":"nearest",
         "classes":["А","Б","no_event"],"no_event":"no_event","threshold":0.3,"extra":1}
        """.utf8))

    /// Корень репозитория: от этого файла вверх до папки с content/signs.csv.
    private var repoRoot: URL {
        var url = URL(fileURLWithPath: #filePath).deletingLastPathComponent()
        while !FileManager.default.fileExists(atPath: url.appendingPathComponent("content/signs.csv").path) {
            url = url.deletingLastPathComponent()
            precondition(url.path != "/", "не нашёл корень репозитория")
        }
        return url
    }

    func testMapsSignIdToClassByGloss() throws {
        let catalog = try SignCatalog.parseCsv(
            "signId,language,gloss_ru,gloss_kz,category,difficulty,video,verified_by\n" +
            "letter_a,rsl,А,,alphabet,1,placeholder,\n" +
            "letter_b,rsl,Б,,alphabet,1,placeholder,\r\n" +
            "kz_a,kzsl,А,А,alphabet,1,placeholder,\n" +
            "hello,rsl,\"Привет, друг\",,words,1,placeholder,\n")
        XCTAssertEqual(catalog.classIndex("letter_a", labels), 0)
        XCTAssertEqual(catalog.classIndex("letter_b", labels), 1)
        XCTAssertNil(catalog.classIndex("kz_a", labels), "другой язык")
        XCTAssertNil(catalog.classIndex("hello", labels), "модель не знает")
        XCTAssertNil(catalog.classIndex("unknown", labels), "нет в таблице")
    }

    func testWrongFormatIsRejected() {
        let bad = Data(#"{"format_version":2,"feature_dim":204,"frames":32,"resample":"nearest","classes":["А"],"threshold":0.3}"#.utf8)
        XCTAssertThrowsError(try ModelLabels.parse(bad))
    }

    func testRealSignsCsvAndModelLabelsWork() throws {
        let root = repoRoot
        let catalog = try SignCatalog.parseCsv(String(contentsOf: root.appendingPathComponent("content/signs.csv"), encoding: .utf8))
        let real = try ModelLabels.parse(Data(contentsOf: root.appendingPathComponent("recognition/src/main/assets/models/alphabet_v2.labels.json")))
        XCTAssertEqual(real.classes.count, 34)
        XCTAssertTrue(real.pose_optional)
        XCTAssertEqual(real.frames, 32)
        XCTAssertFalse(labels.pose_optional, "старые labels.json без поля читаются как false")
        XCTAssertEqual(catalog.classIndex("letter_a", real), real.classes.firstIndex(of: "А"))
        XCTAssertNotNil(catalog.classIndex("letter_a", real))
    }
}
