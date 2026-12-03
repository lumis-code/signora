// Выбор множественной формы, как quantity в Android getQuantityString (правила CLDR для целых чисел).
// Тексты форм приходят из Android strings.xml (ios/tools/android_strings.py → Plurals.json).
public enum PluralRules {
    public static func category(_ n: Int, language: String) -> String {
        let a = abs(n)
        switch language {
        case "ru":
            let m10 = a % 10, m100 = a % 100
            if m10 == 1 && m100 != 11 { return "one" }
            if (2...4).contains(m10) && !(12...14).contains(m100) { return "few" }
            return "many"
        default:
            return a == 1 ? "one" : "other"
        }
    }

    /// Форма для числа: нужная категория, иначе «other», иначе любая.
    public static func pick(_ forms: [String: String], _ n: Int, language: String) -> String? {
        forms[category(n, language: language)] ?? forms["other"] ?? forms.values.first
    }
}
