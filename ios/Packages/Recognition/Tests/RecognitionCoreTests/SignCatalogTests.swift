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

    // MARK: пороги по классам (Android: ModelLabels.thresholdFor) и несколько моделей

    func testClassThresholdsFromLabelsJson() throws {
        let root = repoRoot
        let alphabet = try ModelLabels.parse(Data(contentsOf: root.appendingPathComponent("recognition/src/main/assets/models/alphabet_v2.labels.json")))
        let shch = try XCTUnwrap(alphabet.classes.firstIndex(of: "Щ"))
        let sh = try XCTUnwrap(alphabet.classes.firstIndex(of: "Ш"))
        XCTAssertEqual(alphabet.thresholdFor(shch), 0.3, "Щ: свой порог из labels.json")
        XCTAssertEqual(alphabet.thresholdFor(sh), alphabet.threshold, "Ш: общий порог")
        XCTAssertEqual(alphabet.thresholdFor(999), alphabet.threshold, "нет такого класса — общий порог")
        XCTAssertTrue(labels.class_thresholds.isEmpty, "старые labels.json без поля")
        XCTAssertEqual(labels.thresholdFor(0), 0.3)
    }

    func testVotingIsReadFromLabelsJsonAndDefaultsToAndroidStreak() throws {
        let plain = labels.sessionConfig(SessionConfig())
        XCTAssertEqual(plain.votes.needed, 2, "без полей — как Android: 2 проверки подряд")
        XCTAssertEqual(plain.votes.window, 2)
        let voting = try ModelLabels.parse(Data("""
            {"format_version":1,"feature_dim":204,"frames":24,"resample":"nearest","classes":["А","no_event"],
             "no_event":"no_event","threshold":0.5,"pose_optional":true,"pass_votes":5,"vote_window":8}
            """.utf8))
        let c = voting.sessionConfig(SessionConfig())
        XCTAssertEqual(c.votes.needed, 5)
        XCTAssertEqual(c.votes.window, 8)
        XCTAssertEqual(c.modelFrames, 24)
        XCTAssertTrue(c.poseOptional)
        let half = Data(#"{"format_version":1,"feature_dim":204,"frames":32,"resample":"nearest","classes":["А"],"threshold":0.3,"pass_votes":5}"#.utf8)
        XCTAssertThrowsError(try ModelLabels.parse(half), "только одно поле из двух")
        let wrong = Data(#"{"format_version":1,"feature_dim":204,"frames":32,"resample":"nearest","classes":["А"],"threshold":0.3,"pass_votes":5,"vote_window":3}"#.utf8)
        XCTAssertThrowsError(try ModelLabels.parse(wrong), "голосов больше, чем окно")
    }

    func testWordsGoToWordsModelAndLettersStayWithAlphabet() throws {
        let root = repoRoot
        let catalog = try SignCatalog.parseCsv(String(contentsOf: root.appendingPathComponent("content/signs.csv"), encoding: .utf8))
        let models = try SignModels.all.map { name in
            try ModelLabels.parse(Data(contentsOf: root.appendingPathComponent("recognition/src/main/assets/models/\(SignModels.labelsFile(name))")))
        }
        XCTAssertEqual(SignModels.all, ["alphabet_v2", "words_v3"], "порядок как на Android: буквы, потом слова")
        XCTAssertEqual(models[1].classes.count, 14, "13 слов главы 2 + no_event (Б10)")
        XCTAssertNil(catalog.pick("resp_net", models), "«нет» в Slovo нет — тренировка без ИИ")
        XCTAssertNil(catalog.pick("polite_spasibo", models), "«спасибо» в Slovo нет — тренировка без ИИ")
        XCTAssertEqual(catalog.pick("letter_ya", models)?.model, 0, "буква «Я» — модель букв")
        let ya = try XCTUnwrap(catalog.pick("pron_ya", models))
        XCTAssertEqual(ya.model, 1, "слово «я» — модель слов (регистр различается)")
        XCTAssertEqual(models[1].classes[ya.index], "я")
        XCTAssertEqual(catalog.pick("greet_privet", models)?.model, 1)
        XCTAssertNil(catalog.pick("unknown", models), "нет ни в одной модели — тренировка без ИИ")
        XCTAssertEqual(catalog.pick("greet_privet", [models[0], nil])?.model, nil, "labels слов не прочитался — тренировка")
        XCTAssertEqual(catalog.pick("greet_privet", [nil, models[1]])?.model, 1)
    }
}
