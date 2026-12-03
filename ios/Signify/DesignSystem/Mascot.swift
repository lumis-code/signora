import SwiftUI
import UIKit

/// Позы барса. Картинки — те же PNG, что на Android (app/src/main/res/drawable-nodpi), в бандле без копий.
/// Где какая поза — журнал решений, 2026-12-03.
enum MascotPose: String, CaseIterable {
    case hello = "mascot_hello", reading = "mascot_reading", sleeping = "mascot_sleeping", cheer = "mascot_cheer"
    case thinking = "mascot_thinking", question = "mascot_question", judging = "mascot_judging", mindBlown = "mascot_mindblown"
    case sad = "mascot_sad", oops = "mascot_oops", finger = "mascot_finger", cry = "mascot_cry", sleepy = "mascot_sleepy"

    /// Описание для VoiceOver: та же строка, что на Android (mascot_hello и т.д.).
    var descriptionKey: String { rawValue }
}

struct Mascot: View {
    let pose: MascotPose
    var height: CGFloat = 160
    @Environment(AppEnvironment.self) private var env
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var breathe = false

    var body: some View {
        // Картинки лежат в бандле как файлы (не в каталоге ассетов), поэтому через UIImage(named:).
        Image(uiImage: UIImage(named: pose.rawValue) ?? UIImage())
            .resizable()
            .scaledToFit()
            .frame(height: height)
            .scaleEffect(breathe ? 1.02 : 1, anchor: .bottom)
            .animation(reduceMotion ? nil : .easeInOut(duration: 1.8).repeatForever(autoreverses: true), value: breathe)
            .onAppear { breathe = true }
            .accessibilityLabel(env.strings(pose.descriptionKey))
    }
}
