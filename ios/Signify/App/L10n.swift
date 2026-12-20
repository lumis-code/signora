import Foundation
import SignifyCore

/// Тексты интерфейса. Источник — Android strings.xml (ios/tools/android_strings.py при сборке).
/// Язык интерфейса выбирается в приложении (как на Android), поэтому берём нужный .lproj сами.
final class L10n {
    var locale: AppLocale { didSet { load() } }
    private var bundle: Bundle = .main
    private var plurals: [String: [String: String]] = [:]

    init(locale: AppLocale) { self.locale = locale; load() }

    private func load() {
        let path = Bundle.main.path(forResource: locale.tag, ofType: "lproj")
        bundle = path.flatMap(Bundle.init(path:)) ?? .main
        if let url = bundle.url(forResource: "Plurals", withExtension: "json"), let data = try? Data(contentsOf: url) {
            plurals = (try? JSONDecoder().decode([String: [String: String]].self, from: data)) ?? [:]
        } else {
            plurals = [:]
        }
    }

    /// Строка по имени из strings.xml. Нет строки — само имя (так пропуск сразу виден).
    func callAsFunction(_ key: String, _ args: CVarArg...) -> String {
        let format = bundle.localizedString(forKey: key, value: key, table: nil)
        return args.isEmpty ? format : String(format: format, locale: Locale(identifier: locale.tag), arguments: args)
    }

    /// Множественная форма: count выбирает форму (как quantity на Android), args подставляются.
    func plural(_ key: String, count: Int, _ args: CVarArg...) -> String {
        guard let forms = plurals[key], let format = PluralRules.pick(forms, count, language: locale.tag) else { return key }
        return String(format: format, locale: Locale(identifier: locale.tag), arguments: args.isEmpty ? [count] : args)
    }
}
