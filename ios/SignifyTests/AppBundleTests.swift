import XCTest
import CoreVideo
import ImageIO
import RecognitionAPI
import SignifyCore
@testable import Signify

/// Проверяет, что сборка положила в приложение всё общее с Android: контент, тексты, картинки, шрифт.
/// Запускается на симуляторе (GitHub Actions, macOS).
final class AppBundleTests: XCTestCase {
    private var resources: URL { Bundle.main.resourceURL! }

    func testContentIsBundled() {
        let lib = ContentLibrary(source: DirectoryContentSource(bundleResources: resources))
        XCTAssertNotNil(lib.course(language: "rsl"), "курс mock/course-rsl.json")
        XCTAssertNotNil(lib.lesson(id: "alphabet-01"), "уровень 1 алфавита собирается")
        XCTAssertNotNil(lib.lesson(id: "words-01"), "уровень 1 главы слов собирается")
        XCTAssertTrue(FileManager.default.fileExists(atPath: resources.appendingPathComponent("signs.csv").path))
    }

    func testStringsFromAndroidInBothLanguages() {
        for (lang, expected) in [("ru", "Главная"), ("en", "Home")] {
            let bundle = Bundle(path: Bundle.main.path(forResource: lang, ofType: "lproj")!)!
            XCTAssertEqual(bundle.localizedString(forKey: "tab_home", value: nil, table: nil), expected)
            XCTAssertNotNil(bundle.url(forResource: "Plurals", withExtension: "json"))
        }
        XCTAssertEqual(L10n(locale: .ru).plural("days", count: 5), "5 дней")
        XCTAssertEqual(L10n(locale: .en).plural("days", count: 1), "1 day")
    }

    func testMascotImagesAndFont() {
        for pose in MascotPose.allCases { XCTAssertNotNil(UIImage(named: pose.rawValue), pose.rawValue) }
        XCTAssertNotNil(UIFont(name: "Nunito", size: 17) ?? UIFont.fontNames(forFamilyName: "Nunito").first.flatMap { UIFont(name: $0, size: 17) }, "шрифт Nunito")
    }

    /// Иконка (В2): 1024×1024 без прозрачности (App Store не принимает альфу; углы iOS скругляет сама).
    /// Файл каталога ассетов читается из исходников: тест идёт на том же Mac, где собирается приложение.
    func testAppIconIsOpaque1024() throws {
        let url = URL(fileURLWithPath: #filePath).deletingLastPathComponent().deletingLastPathComponent()
            .appendingPathComponent("Signify/Resources/Assets.xcassets/AppIcon.appiconset/AppIcon-1024.png")
        let source = try XCTUnwrap(CGImageSourceCreateWithURL(url as CFURL, nil), url.path)
        let image = try XCTUnwrap(CGImageSourceCreateImageAtIndex(source, 0, nil))
        XCTAssertEqual(image.width, 1024)
        XCTAssertEqual(image.height, 1024)
        XCTAssertTrue([CGImageAlphaInfo.none, .noneSkipFirst, .noneSkipLast].contains(image.alphaInfo), "без альфа-канала")
    }

    /// Уроки по моделям букв и слов (как Android); проверка ИИ включена флагом RecognizerProvider.useRealRecognizer.
    func testModelCoverageAndAiCheckFlag() {
        let coverage = RecognizerProvider.coverage(resources: resources)
        XCTAssertTrue(coverage.contains("letter_a"), "буквы — модель букв")
        XCTAssertTrue(coverage.contains("greet_privet"), "слова главы 2 — модель слов")
        XCTAssertEqual(RecognizerProvider.aiCheckEnabled(RecognizerProvider.create()), RecognizerProvider.useRealRecognizer)
    }

    /// Модели распознавания лежат в бандле приложения (пакет Recognition, папка Models).
    func testRecognitionModelsAreBundled() throws {
        let bundles = try FileManager.default.contentsOfDirectory(at: Bundle.main.bundleURL, includingPropertiesForKeys: nil)
        let rec = try XCTUnwrap(bundles.first { $0.lastPathComponent.hasPrefix("Recognition_Recognition") }, "нет бандла Recognition")
        for name in ["alphabet_v2.tflite", "alphabet_v2.labels.json", "words_v2.tflite", "words_v2.labels.json",
                     "hand_landmarker.task", "pose_landmarker_full.task"] {
            XCTAssertTrue(FileManager.default.fileExists(atPath: rec.appendingPathComponent("Models/\(name)").path), name)
        }
    }

    /// labels.json, по которым приложение решает, какие жесты проверяет ИИ (покрытие), те же, что у распознавателя:
    /// иначе урок обещал бы проверку жеста, которого модель не знает, или наоборот.
    func testAppLabelsMatchRecognizerModels() throws {
        let bundles = try FileManager.default.contentsOfDirectory(at: Bundle.main.bundleURL, includingPropertiesForKeys: nil)
        let rec = try XCTUnwrap(bundles.first { $0.lastPathComponent.hasPrefix("Recognition_Recognition") }, "нет бандла Recognition")
        XCTAssertFalse(RecognizerProvider.labelsFiles.isEmpty)
        for name in RecognizerProvider.labelsFiles {
            let app = try Data(contentsOf: resources.appendingPathComponent(name))
            let model = try Data(contentsOf: rec.appendingPathComponent("Models/\(name)"))
            XCTAssertEqual(app, model, "\(name) в приложении и в пакете Recognition различаются")
        }
    }

    /// SignCheck (камера → распознаватель) с заглушкой: засчитывает после 30 кадров и только во время проверки.
    func testSignCheckWithFakeRecognizer() throws {
        var pb: CVPixelBuffer?
        XCTAssertEqual(CVPixelBufferCreate(nil, 4, 4, kCVPixelFormatType_32BGRA, nil, &pb), kCVReturnSuccess)
        let pixels = try XCTUnwrap(pb)
        let check = SignCheck(FakeSignRecognizer())
        XCTAssertNil(check.onFrame(pixels, timestampMs: 0), "до «Я готов» кадры не считаются")
        check.start("letter_a")
        for i in 0..<29 { XCTAssertNil(check.onFrame(pixels, timestampMs: Int64(i * 33))) }
        let r = try XCTUnwrap(check.onFrame(pixels, timestampMs: 1000)?.checkResult)
        XCTAssertTrue(r.recognized)
        XCTAssertNil(check.onFrame(pixels, timestampMs: 1033), "после решения проверка остановлена")
    }
}
