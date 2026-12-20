import XCTest

/// Нажимает кнопки, как ученик: вкладки, магазин с покупкой, достижения, урок.
/// Режим -uiPreview: данные только в памяти, 3 уровня алфавита уже пройдены движком урока.
final class NavigationUITests: XCTestCase {
    private func launch() -> XCUIApplication {
        let app = XCUIApplication()
        app.launchArguments = ["-uiPreview", "YES", "-locale", "en", "-theme", "light", "-seedLevels", "3"]
        app.launch()
        return app
    }

    func testTabsShopPurchaseAchievementsAndLesson() {
        let app = launch()
        let tabs = app.tabBars.firstMatch
        XCTAssertTrue(tabs.waitForExistence(timeout: 10))
        for name in ["Course", "Progress", "Settings", "Home"] {
            tabs.buttons[name].tap()
            XCTAssertTrue(tabs.buttons[name].isSelected, name)
        }

        // Прогресс → Магазин → купить заморозку → баланс уменьшился.
        tabs.buttons["Progress"].tap()
        app.buttons["Shop"].firstMatch.tap()
        let buy = app.buttons["Buy for 200 XP"].firstMatch
        XCTAssertTrue(buy.waitForExistence(timeout: 5))
        let balanceBefore = app.descendants(matching: .any).matching(NSPredicate(format: "label BEGINSWITH 'You can spend'")).firstMatch.label
        buy.tap()
        app.buttons["Yes, buy"].tap()
        XCTAssertTrue(app.buttons["OK"].waitForExistence(timeout: 5))
        app.buttons["OK"].tap()
        XCTAssertTrue(app.staticTexts["In stock: 1 of 2"].waitForExistence(timeout: 5), "заморозка в запасе")
        let balanceAfter = app.descendants(matching: .any).matching(NSPredicate(format: "label BEGINSWITH 'You can spend'")).firstMatch.label
        XCTAssertFalse(balanceBefore.isEmpty)
        XCTAssertNotEqual(balanceBefore, balanceAfter, "XP списались")
        app.navigationBars.buttons.firstMatch.tap()

        // Достижения.
        app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Achievements'")).firstMatch.tap()
        XCTAssertTrue(app.navigationBars["Achievements"].waitForExistence(timeout: 5))
        app.navigationBars.buttons.firstMatch.tap()

        // Главная → Продолжить → Начать → урок открылся → закрыть.
        tabs.buttons["Home"].tap()
        app.buttons["Continue"].firstMatch.tap()
        let start = app.buttons["Start"].firstMatch
        XCTAssertTrue(start.waitForExistence(timeout: 5))
        start.tap()
        let close = app.buttons["Leave the lesson"].firstMatch
        XCTAssertTrue(close.waitForExistence(timeout: 5), "урок открылся")
    }

    /// Первый запуск (-route onboarding): онбординг с пропусками до плана, «Начать обучение» → вкладки.
    func testFirstLaunchOnboardingToHome() {
        let app = XCUIApplication()
        app.launchArguments = ["-uiPreview", "YES", "-locale", "en", "-theme", "light", "-route", "onboarding"]
        app.launch()
        XCTAssertFalse(app.tabBars.firstMatch.exists, "первый запуск — не главная")
        func tap(_ button: String, thenSee title: String) {
            let b = app.buttons[button].firstMatch
            XCTAssertTrue(b.waitForExistence(timeout: 5), button)
            b.tap()
            XCTAssertTrue(app.staticTexts[title].waitForExistence(timeout: 5), title)
        }
        tap("Get Started", thenSee: "Choose your app language")
        tap("Next", thenSee: "What sign language would you like to learn?")
        tap("Next", thenSee: "Why are you learning sign language?")
        tap("Skip", thenSee: "How well do you know RSL?")
        tap("Skip", thenSee: "How much time per day?")
        tap("Next", thenSee: "Remind you to practice?")
        tap("Skip", thenSee: "Your plan")
        app.buttons["Start learning"].firstMatch.tap()
        XCTAssertTrue(app.tabBars.firstMatch.waitForExistence(timeout: 5), "после плана — главная")
    }
}
