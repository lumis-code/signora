import Combine
import Foundation
import SignifyCore

/// Состояние онбординга для SwiftUI: обёртка над OnboardingFlow (логика в SignifyCore, проверена тестами).
final class OnboardingModel: ObservableObject {
    let flow: OnboardingFlow
    /// Растёт после каждого изменения: экраны перерисовываются и читают состояние из `flow`.
    @Published private(set) var revision = 0
    /// Приветствие уже появилось: при смене языка интерфейса экран пересоздаётся, но анимацию не повторяем.
    var welcomeAppeared = false

    /// Направление перехода для анимации шага. Меняется на кадр раньше самого шага: уходящий экран
    /// SwiftUI анимирует переходом из своего последнего кадра, и он должен уже знать новое направление.
    @Published private(set) var forward = true

    init(flow: OnboardingFlow) {
        self.flow = flow
        flow.onChange = { [weak self] in self?.revision &+= 1 }
    }

    func next() { move(forward: true, flow.next) }
    func back() { move(forward: false, flow.back) }
    func skip() { move(forward: true, flow.skip) }
    /// «Дальше» в тесте уровня: следующий вопрос или (тест закончен) переход к плану.
    func continuePlacement() { move(forward: true, flow.continuePlacement) }

    private func move(forward: Bool, _ action: @escaping () -> Void) {
        guard self.forward != forward else { return action() }
        self.forward = forward
        DispatchQueue.main.async(execute: action)
    }
}

/// Режим просмотра: `-route onboarding` и `-route onboarding:<шаг>` (скриншоты в CI, UI-тест первого запуска).
/// До нужного шага онбординг проходится настоящим движком, ответы — как у ученика, который выбрал всё сам.
struct OnboardingPreview: Equatable {
    enum Target: Equatable {
        case step(OnboardingStep)
        /// Первый вопрос теста уровня.
        case placementQuestion
    }

    let target: Target

    init?(route: String) {
        if route == "onboarding" { target = .step(.welcome); return }
        guard route.hasPrefix("onboarding:") else { return nil }
        let name = String(route.dropFirst("onboarding:".count))
        if name == "placement_question" { target = .placementQuestion; return }
        guard let step = OnboardingStep(rawValue: name) else { return nil }
        target = .step(step)
    }

    func apply(to flow: OnboardingFlow) {
        guard target != .step(.welcome) else { return }
        flow.selectGoal(.communication)
        flow.selectLevel(.basics)
        flow.selectReminder(OnboardingFlow.reminderTimes[2])
        let stop: OnboardingStep
        switch target {
        case .step(let s): stop = s
        case .placementQuestion: stop = .placement
        }
        var moves = 0
        while flow.step != stop, flow.step != .placement, moves < 20 { flow.next(); moves += 1 }
        guard flow.step == .placement, stop != .placement || target == .placementQuestion else { return }
        flow.startPlacement()
        if target == .placementQuestion { return }
        // План после теста: три верных ответа, потом две ошибки подряд (тест останавливается).
        let pattern: [Bool] = [true, true, true, false, false]
        var k = 0
        while flow.step == .placement, let item = flow.placementShown, k < 50 {
            flow.pickPlacement(pattern[k % pattern.count] ? item.exercise.answer : "?")
            flow.continuePlacement()
            k += 1
        }
        if flow.step != stop { flow.next() }
    }
}
