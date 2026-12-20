import Foundation

// Порт app/recognition/RecognitionCoverage.kt: какие жесты распознаватель РЕАЛЬНО проверяет.
// signs.csv (signId → gloss_ru) + labels.json модели (классы). Для остальных жестов
// камера — тренировка без ИИ, иначе ученик увидел бы «верно» без настоящей проверки.
public enum RecognitionCoverage {
    /// Возвращает signId → имя класса модели.
    public static func compute(signsCsv: String, labelsJson: String, language: String = "rsl") -> [String: String] {
        guard let labels = try? JSONSerialization.jsonObject(with: Data(labelsJson.utf8)) as? [String: Any] else { return [:] }
        let classes = Set((labels["classes"] as? [Any] ?? []).compactMap { $0 as? String })
        let noEvent = labels["no_event"] as? String
        let rows = signsCsv.split(omittingEmptySubsequences: false, whereSeparator: \.isNewline)
            .map(String.init).filter { !$0.trimmingCharacters(in: .whitespaces).isEmpty }.map(split)
        guard let header = rows.first,
              let id = header.firstIndex(of: "signId"), let lang = header.firstIndex(of: "language"), let gloss = header.firstIndex(of: "gloss_ru")
        else { return [:] }
        var out = [String: String]()
        for r in rows.dropFirst() where r.count > max(id, lang, gloss) {
            if r[lang] == language && classes.contains(r[gloss]) && r[gloss] != noEvent { out[r[id]] = r[gloss] }
        }
        return out
    }

    /// Покрытие нескольких моделей (`labelsJsons` в порядке проверки, как в распознавателе):
    /// если класс есть у двух моделей, жест проверяет первая (Android: RecognitionCoverage.computeAll).
    public static func computeAll(signsCsv: String, labelsJsons: [String], language: String = "rsl") -> [String: String] {
        labelsJsons.reduce(into: [String: String]()) { known, labels in
            known.merge(compute(signsCsv: signsCsv, labelsJson: labels, language: language)) { first, _ in first }
        }
    }

    /// Простая строка CSV с кавычками (как в recognition/SignCatalog).
    static func split(_ line: String) -> [String] {
        var out = [String]()
        var cur = ""
        var quoted = false
        let chars = Array(line)
        var i = 0
        while i < chars.count {
            let c = chars[i]
            if c == "\"" && quoted && i + 1 < chars.count && chars[i + 1] == "\"" { cur.append("\""); i += 1 }
            else if c == "\"" { quoted.toggle() }
            else if c == "," && !quoted { out.append(cur.trimmingCharacters(in: .whitespaces)); cur = "" }
            else { cur.append(c) }
            i += 1
        }
        out.append(cur.trimmingCharacters(in: .whitespaces))
        return out
    }
}
