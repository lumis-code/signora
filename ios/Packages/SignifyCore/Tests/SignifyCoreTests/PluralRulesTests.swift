import XCTest
@testable import SignifyCore

final class PluralRulesTests: XCTestCase {
    func testRussian() {
        let cases: [(Int, String)] = [(0, "many"), (1, "one"), (2, "few"), (4, "few"), (5, "many"), (11, "many"), (12, "many"), (14, "many"),
                                      (21, "one"), (22, "few"), (25, "many"), (101, "one"), (111, "many"), (112, "many"), (122, "few")]
        for (n, c) in cases { XCTAssertEqual(PluralRules.category(n, language: "ru"), c, "\(n)") }
        let days = ["one": "%ld день", "few": "%ld дня", "many": "%ld дней", "other": "%ld дня"]
        XCTAssertEqual(PluralRules.pick(days, 5, language: "ru"), "%ld дней")
    }

    func testEnglish() {
        XCTAssertEqual(PluralRules.category(1, language: "en"), "one")
        XCTAssertEqual(PluralRules.category(0, language: "en"), "other")
        XCTAssertEqual(PluralRules.category(2, language: "en"), "other")
        XCTAssertEqual(PluralRules.pick(["one": "a"], 3, language: "en"), "a")
    }
}
