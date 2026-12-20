import SignifyCore
import SignifyData
import SwiftUI
import UIKit

// Порт ui/settings/SettingsScreen.kt.
// Аккаунт: регистрации и входа на iOS нет (по решению Ассема), поэтому только «Гость» и пояснение,
// без кнопки «Создать аккаунт».

struct SettingsScreen: View {
    @EnvironmentObject private var env: AppEnvironment

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: Spacing.sm) {
                Text(env.strings("tab_settings")).font(SignifyFont.headlineMedium()).accessibilityAddTraits(.isHeader)

                // Два независимых выбора: язык интерфейса и изучаемый жестовый язык.
                SettingsSection(title: env.strings("settings_app_language"))
                ForEach(AppLocale.supported, id: \.self) { locale in
                    OptionCard(title: locale.nativeName, systemImage: "globe",
                               state: locale == env.locale ? .selected : .idle) { env.locale = locale }
                }

                SettingsSection(title: env.strings("settings_learning_language"))
                ForEach(SignLanguages.all, id: \.id) { language in
                    SignLanguageOption(language: language, selected: env.profile.languageCode == language.id) {
                        if language.available { env.profile.languageCode = language.id }
                    }
                }
                Text(env.strings("settings_learning_language_note")).font(SignifyFont.bodySmall())
                    .foregroundStyle(SignifyColor.onSurfaceVariant).paragraph()

                SettingsSection(title: env.strings("settings_theme"))
                ForEach(ThemeMode.allCases, id: \.self) { m in
                    OptionCard(title: themeTitle(m), systemImage: themeIcon(m), state: m == env.themeMode ? .selected : .idle) {
                        env.themeMode = m
                    }
                }

                SettingsSection(title: env.strings("settings_daily"))
                ForEach(DailyGoal.allCases, id: \.self) { g in
                    OptionCard(title: env.strings("daily_\(g.rawValue.lowercased())"), systemImage: "clock",
                               state: g == env.profile.dailyGoal ? .selected : .idle) { env.profile.dailyGoal = g }
                }

                // Ежедневное напоминание: те же варианты, что в онбординге. Разрешение спрашивается при выборе времени.
                SettingsSection(title: env.strings("onb_reminder"))
                ForEach(OnboardingFlow.reminderTimes, id: \.self) { time in
                    OptionCard(title: time.label, systemImage: "bell.fill", state: env.profile.reminder == time ? .selected : .idle) {
                        env.setReminder(time)
                    }
                }
                OptionCard(title: env.strings("onb_no_reminder"), systemImage: "bell.slash.fill",
                           state: env.profile.reminder == nil ? .selected : .idle) { env.setReminder(nil) }
                if env.profile.reminder != nil, env.reminderPermission == .denied {
                    ReminderBlockedNote()
                } else if let time = env.profile.reminder, env.reminderPermission == .notAsked {
                    // Время есть, а разрешение ни разу не спрашивали: кнопка «Включить» покажет системный вопрос.
                    ReminderEnableNote { env.setReminder(time) }
                }

                SettingsSection(title: env.strings("settings_account"))
                SignifyCard {
                    Text(env.strings("guest")).font(SignifyFont.titleMedium())
                    Text(env.strings("settings_guest_note")).font(SignifyFont.bodyLarge()).foregroundStyle(SignifyColor.onSurfaceVariant).paragraph()
                }

                SettingsSection(title: env.strings("settings_demo_section"))
                NavigationLink(value: Route.demo) {
                    HStack(spacing: Spacing.sm) {
                        Image(systemName: "flask.fill").foregroundStyle(SignifyColor.primary)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(env.strings("settings_demo")).font(SignifyFont.titleMedium())
                            Text(env.strings("settings_demo_sub")).font(SignifyFont.bodyMedium()).foregroundStyle(SignifyColor.onSurfaceVariant).paragraph()
                        }
                        Spacer(minLength: 0)
                        MockBadge()
                        Image(systemName: "chevron.right").font(.system(size: 15, weight: .bold)).foregroundStyle(SignifyColor.primary)
                    }
                    .padding(Spacing.md + 4)
                }
                .buttonStyle(ChunkyStyle(face: SignifyColor.surfaceContainer, content: SignifyColor.onSurface, edge: SignifyColor.cardEdge,
                                         depth: 4, radius: Radius.lg, minHeight: 0, hPadding: 0, vPadding: 0, textAlignment: .leading))

                SettingsSection(title: env.strings("settings_about"))
                SignifyCard {
                    BrandLogo(height: 30)
                    Text(env.strings("settings_version", appVersion)).font(SignifyFont.bodyMedium()).padding(.top, Spacing.sm)
                    Text(env.strings("settings_about_text")).font(SignifyFont.bodySmall()).foregroundStyle(SignifyColor.onSurfaceVariant).paragraph()
                }
            }
            .padding(Spacing.md)
            .padding(.bottom, Spacing.lg)
            .contentWidth()
        }
        .tabRoot()
    }

    private var appVersion: String {
        let info = Bundle.main.infoDictionary
        let v = info?["CFBundleShortVersionString"] as? String ?? "?"
        let b = info?["CFBundleVersion"] as? String ?? "?"
        return "\(v) (\(b))"
    }

    private func themeTitle(_ m: ThemeMode) -> String {
        switch m {
        case .system: env.strings("theme_system")
        case .light: env.strings("theme_light")
        case .dark: env.strings("theme_dark")
        }
    }

    private func themeIcon(_ m: ThemeMode) -> String {
        switch m {
        case .system: "circle.lefthalf.filled"
        case .light: "sun.max.fill"
        case .dark: "moon.fill"
        }
    }
}

private struct SettingsSection: View {
    let title: String
    var body: some View {
        Text(title).font(SignifyFont.titleMedium()).foregroundStyle(SignifyColor.onSurfaceVariant)
            .padding(.top, Spacing.md).padding(.bottom, 2)
            .accessibilityAddTraits(.isHeader)
    }
}

/// Уведомления запрещены: сонный барс и как включить в настройках iPhone. Время напоминания при этом сохранено.
struct ReminderBlockedNote: View {
    @EnvironmentObject private var env: AppEnvironment
    @Environment(\.openURL) private var openURL

    var body: some View {
        SignifyCard {
            HStack(alignment: .top, spacing: Spacing.sm) {
                Mascot(.sleepy, size: MascotSize.note, animated: false)
                Text(env.strings("reminder_blocked")).font(SignifyFont.bodyLarge()).paragraph()
            }
            SecondaryButton(env.strings("camera_open_settings")) {
                if let url = URL(string: UIApplication.openSettingsURLString) { openURL(url) }
            }
            .padding(.top, Spacing.sm)
        }
    }
}

/// Время напоминания выбрано, но уведомления ещё не разрешены: кнопка «Включить» спрашивает разрешение
/// и ставит напоминания на это время.
struct ReminderEnableNote: View {
    let onEnable: () -> Void
    @EnvironmentObject private var env: AppEnvironment

    var body: some View {
        SignifyCard {
            HStack(alignment: .top, spacing: Spacing.sm) {
                Mascot(.sleepy, size: 64, animated: false)
                Text(env.strings("reminder_not_asked")).font(SignifyFont.bodyLarge()).paragraph()
            }
            PrimaryButton(env.strings("reminder_enable"), action: onEnable)
                .padding(.top, Spacing.sm)
        }
    }
}

/// Карточка жестового языка: недоступные выбрать нельзя («Скоро»).
private struct SignLanguageOption: View {
    let language: SignLanguage
    let selected: Bool
    let onSelect: () -> Void
    @EnvironmentObject private var env: AppEnvironment

    var body: some View {
        let available = language.available
        let status = available ? env.strings("sl_available") : env.strings("soon")
        OptionCard(title: signLanguageTitle(language.id, env),
                   subtitle: "\(env.strings("sl_\(language.id)_region")) · \(status)",
                   systemImage: available ? "hand.raised.fill" : "lock.fill",
                   state: !available ? .disabled : (selected ? .selected : .idle),
                   action: onSelect)
    }
}

/// Демо-уроки со всеми типами заданий (MOCK DATA). Не входят в курс.
struct DemoLessonsScreen: View {
    @EnvironmentObject private var env: AppEnvironment

    var body: some View {
        let lessons = (env.content.course(language: "rsl")?.demoLessonIds ?? []).compactMap { env.lessonInfo($0) }
        Group {
            if lessons.isEmpty {
                EmptyStateView(text: env.strings("demo_none"))
            } else {
                ScrollView {
                    VStack(alignment: .leading, spacing: Spacing.md) {
                        Text(env.strings("demo_note")).font(SignifyFont.bodyLarge()).foregroundStyle(SignifyColor.onSurfaceVariant).paragraph()
                        ForEach(lessons, id: \.id) { l in
                            SignifyCard(action: { env.openLesson = LessonLaunch(id: l.id) }) {
                                HStack {
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(l.title).font(SignifyFont.titleMedium())
                                        Text(typeNames(l)).font(SignifyFont.bodySmall()).foregroundStyle(SignifyColor.onSurfaceVariant).paragraph()
                                    }
                                    Spacer(minLength: 0)
                                    MockBadge()
                                }
                            }
                        }
                    }
                    .padding(Spacing.md)
                    .contentWidth()
                }
            }
        }
        .background(SignifyColor.background.ignoresSafeArea())
        .navigationTitle(env.strings("settings_demo"))
    }

    private func typeNames(_ l: Lesson) -> String {
        var seen: [String] = []
        for t in l.exercises.map(\.type) where !seen.contains(t) { seen.append(t) }
        return seen.map { t in
            switch t {
            case "watch_learn", "recognize", "choose_sign", "recall", "practice", "conversation": env.strings("type_\(t)")
            default: t
            }
        }.joined(separator: " · ")
    }
}
