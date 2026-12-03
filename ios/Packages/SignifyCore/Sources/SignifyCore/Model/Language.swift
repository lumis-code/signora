// Порт domain/model/Language.kt и domain/locale/AppLocale.kt.
// Изучаемый ЖЕСТОВЫЙ язык и язык ИНТЕРФЕЙСА — разные вещи и не смешиваются.

public struct SignLanguage: Equatable, Sendable {
    public enum Status: Sendable { case available, comingSoon }
    public var id: String
    public var status: Status
    public var courseId: String?
    /// На каком языке пишутся значения жестов в курсе.
    public var glossLanguage: String
    public var fingerspelling: Fingerspelling?
    public var available: Bool { status == .available && courseId != nil }
}

public struct Fingerspelling: Equatable, Sendable {
    public var script: String
    public var letters: Int
}

public enum SignLanguages {
    public static let rslId = "rsl"
    public static let aslId = "asl"
    public static let bslId = "bsl"
    public static let rsl = SignLanguage(id: rslId, status: .available, courseId: "rsl", glossLanguage: "ru",
                                         fingerspelling: Fingerspelling(script: "cyrillic-ru", letters: 33))
    /// ASL и BSL — разные языки, курсов пока нет.
    public static let asl = SignLanguage(id: aslId, status: .comingSoon, courseId: nil, glossLanguage: "en", fingerspelling: nil)
    public static let bsl = SignLanguage(id: bslId, status: .comingSoon, courseId: nil, glossLanguage: "en", fingerspelling: nil)
    public static let all = [rsl, asl, bsl]
    public static let defaultLanguage = rsl
    public static func byId(_ id: String?) -> SignLanguage? { all.first { $0.id == id } }
}

/// Язык интерфейса приложения.
public enum AppLocale: String, CaseIterable, Sendable {
    case ru, en

    public var tag: String { rawValue }
    /// Название на самом этом языке — не переводится.
    public var nativeName: String { self == .ru ? "Русский" : "English" }
    public var ready: Bool { true }

    public static var supported: [AppLocale] { allCases.filter(\.ready) }
    /// Если язык телефона не поддерживается.
    public static let fallback: AppLocale = .en

    public static func byTag(_ tag: String?) -> AppLocale? {
        guard let tag else { return nil }
        let lang = tag.split(separator: "-").first.map(String.init) ?? tag
        let base = (lang.split(separator: "_").first.map(String.init) ?? lang).lowercased()
        return supported.first { $0.tag == base }
    }

    /// Первый запуск: первый поддерживаемый язык телефона, иначе английский.
    /// Тем, кто уже учился до появления выбора языка, оставляем русский.
    public static func resolveFirstRun(systemTags: [String], existingUser: Bool) -> AppLocale {
        if existingUser { return .ru }
        return systemTags.lazy.compactMap { byTag($0) }.first ?? fallback
    }
}
