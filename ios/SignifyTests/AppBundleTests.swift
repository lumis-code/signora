import XCTest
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

    /// Решение 2026-12-03: уроки по модели алфавита (как Android), а проверка ИИ выключена до распознавателя Алихана.
    func testModelCoverageButNoAiCheckYet() {
        XCTAssertFalse(RecognizerProvider.coverage(resources: resources).isEmpty)
        XCTAssertFalse(RecognizerProvider.aiCheckEnabled(RecognizerProvider.create()))
    }
}
