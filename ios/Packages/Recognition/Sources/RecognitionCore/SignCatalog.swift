import Foundation

// Перенос Android recognition/.../SignCatalog.kt: labels.json модели и связь signId -> класс модели.

/// labels.json рядом с моделью (его пишет ml/train/train.py).
public struct ModelLabels: Decodable, Equatable, Sendable {
    public let format_version: Int
    public let feature_dim: Int
    public let frames: Int
    public let resample: String
    public let classes: [String]
    public let no_event: String?
    public let threshold: Float
    /// Модель обучена работать без плеч в кадре (камера близко). У старых моделей поля нет.
    public let pose_optional: Bool

    public enum LabelsError: Error, Equatable { case wrongFormat(String) }

    private enum CodingKeys: String, CodingKey { case format_version, feature_dim, frames, resample, classes, no_event, threshold, pose_optional }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        format_version = try c.decode(Int.self, forKey: .format_version)
        feature_dim = try c.decode(Int.self, forKey: .feature_dim)
        frames = try c.decode(Int.self, forKey: .frames)
        resample = try c.decode(String.self, forKey: .resample)
        classes = try c.decode([String].self, forKey: .classes)
        no_event = try c.decodeIfPresent(String.self, forKey: .no_event)
        threshold = try c.decode(Float.self, forKey: .threshold)
        pose_optional = try c.decodeIfPresent(Bool.self, forKey: .pose_optional) ?? false
    }

    public static func parse(_ data: Data) throws -> ModelLabels {
        let l = try JSONDecoder().decode(ModelLabels.self, from: data)
        guard l.format_version == FeatureFormat.version else { throw LabelsError.wrongFormat("модель для формата v\(l.format_version), а код для v\(FeatureFormat.version)") }
        guard l.feature_dim == FeatureFormat.dim else { throw LabelsError.wrongFormat("модель ждёт \(l.feature_dim) признаков") }
        guard l.resample == "nearest" else { throw LabelsError.wrongFormat("неизвестный способ приведения длины: \(l.resample)") }
        return l
    }
}

/// Связь signId (из content/signs.csv) с классом модели. Класс ищем по gloss_ru: у буквы А gloss_ru = "А",
/// и модель тоже называет класс "А". Язык должен совпадать с языком модели (сейчас только rsl).
public struct SignCatalog: Sendable {
    private let glossBySign: [String: (language: String, gloss: String)]

    public init(_ glossBySign: [String: (language: String, gloss: String)]) { self.glossBySign = glossBySign }

    /// Индекс класса модели для signId или nil, если модель этот жест не знает.
    public func classIndex(_ signId: String, _ labels: ModelLabels, modelLanguage: String = "rsl") -> Int? {
        guard let entry = glossBySign[signId], entry.language == modelLanguage else { return nil }
        guard let i = labels.classes.firstIndex(of: entry.gloss), entry.gloss != labels.no_event else { return nil }
        return i
    }

    /// Разбор signs.csv: signId,language,gloss_ru,... (поддерживает кавычки).
    public static func parseCsv(_ text: String) throws -> SignCatalog {
        let rows = text.split(omittingEmptySubsequences: false, whereSeparator: { $0 == "\n" })
            .map(String.init).filter { !$0.trimmingCharacters(in: .whitespaces).isEmpty }.map(splitCsvLine)
        guard let header = rows.first else { return SignCatalog([:]) }
        guard let id = header.firstIndex(of: "signId"), let lang = header.firstIndex(of: "language"),
              let gloss = header.firstIndex(of: "gloss_ru") else {
            throw ModelLabels.LabelsError.wrongFormat("в signs.csv нет колонок signId, language, gloss_ru")
        }
        var map: [String: (language: String, gloss: String)] = [:]
        for r in rows.dropFirst() where r.count > max(id, lang, gloss) { map[r[id]] = (r[lang], r[gloss]) }
        return SignCatalog(map)
    }

    private static func splitCsvLine(_ line: String) -> [String] {
        var out: [String] = []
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
        var last = cur.trimmingCharacters(in: .whitespaces)
        while last.hasSuffix("\r") { last.removeLast() }
        out.append(last)
        return out
    }
}
