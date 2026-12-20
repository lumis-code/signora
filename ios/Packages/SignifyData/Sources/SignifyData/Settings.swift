import Foundation
import SignifyCore

// Порт ProfileRepository, SettingsRepository, AppLocaleStore. На iOS — UserDefaults,
// ключи как на Android, чтобы при синхронизации поля совпадали.

/// Ключ-значение (UserDefaults в приложении, словарь в тестах).
public protocol KeyValueStore: AnyObject {
    func string(forKey key: String) -> String?
    func set(_ value: String?, forKey key: String)
}

extension UserDefaults: KeyValueStore {
    public func set(_ value: String?, forKey key: String) { set(value as Any?, forKey: key) }
}

public final class MemoryKeyValueStore: KeyValueStore {
    private var values = [String: String]()
    public init() {}
    public func string(forKey key: String) -> String? { values[key] }
    public func set(_ value: String?, forKey key: String) { values[key] = value }
}

/// Тема: как в системе, светлая или тёмная.
public enum ThemeMode: String, CaseIterable, Sendable { case system = "SYSTEM", light = "LIGHT", dark = "DARK" }

/// Профиль ученика (онбординг, цель, напоминание) и настройки.
public final class ProfileStore {
    static let profileKey = "profile_json"
    static let themeKey = "theme_mode"
    static let localeKey = "app_locale"
    static let deviceKey = "device_id"

    private let kv: KeyValueStore
    public init(kv: KeyValueStore) { self.kv = kv }

    public var profile: UserProfile {
        get { kv.string(forKey: Self.profileKey).flatMap { try? JSONDecoder().decode(UserProfile.self, from: Data($0.utf8)) } ?? UserProfile() }
        set { kv.set((try? JSONEncoder().encode(newValue)).flatMap { String(data: $0, encoding: .utf8) }, forKey: Self.profileKey) }
    }

    public func edit(_ change: (inout UserProfile) -> Void) { var p = profile; change(&p); profile = p }

    /// Открыть ли при запуске онбординг (первый запуск). Повторный запуск — сразу главная.
    /// Кто уже учился на iOS до появления онбординга (`hasLearningHistory`: в журнале есть уроки),
    /// его не проходит: флаг ставится сразу, как после «Начать учиться».
    public func needsOnboarding(hasLearningHistory: Bool) -> Bool {
        if profile.onboardingCompleted { return false }
        if hasLearningHistory {
            edit { $0.onboardingCompleted = true }
            return false
        }
        return true
    }

    public var themeMode: ThemeMode {
        get { kv.string(forKey: Self.themeKey).flatMap(ThemeMode.init(rawValue:)) ?? .system }
        set { kv.set(newValue.rawValue, forKey: Self.themeKey) }
    }

    /// Язык интерфейса. nil — ещё не выбран (первый запуск).
    public var appLocale: AppLocale? {
        get { AppLocale.byTag(kv.string(forKey: Self.localeKey)) }
        set { kv.set(newValue?.tag, forKey: Self.localeKey) }
    }

    /// Постоянный id этого телефона (для будущей синхронизации). Не связан с человеком.
    public var deviceId: String {
        if let id = kv.string(forKey: Self.deviceKey) { return id }
        let id = UUID().uuidString.lowercased()
        kv.set(id, forKey: Self.deviceKey)
        return id
    }
}
