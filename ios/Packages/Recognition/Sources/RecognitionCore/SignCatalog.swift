import Foundation

// Перенос Android recognition/.../SignCatalog.kt: labels.json модели и связь signId -> класс модели.

/// Модели жестов по порядку проверки (Android: MediaPipeSignRecognizer.DEFAULT_MODELS).
/// Имя = файлы `<имя>.tflite` и `<имя>.labels.json` из recognition/src/main/assets/models;
/// классы, пороги и настройки каждой модели читаются из её labels.json.
public enum SignModels {
    /// Буквы дактиля (Bukva + Slovo). Только для тестов, в релиз не идёт.
    public static let alphabet = "alphabet_v2"
    /// 13 слов главы 2 (Б10: Slovo, предобучение на всех словах Slovo без тестовых людей, ансамбль двух моделей; ml/datasets/slovo_words.csv).
    /// «нет» и «спасибо» в Slovo нет — модель их не знает, в уроке это тренировка без проверки ИИ. Только для тестов.
    public static let words = "words_v3"
    /// Все модели по умолчанию, в порядке проверки: если класс есть у двух, жест проверяет первая.
    public static let all = [alphabet, words]

    public static func labelsFile(_ name: String) -> String { "\(name).labels.json" }
    public static func modelFile(_ name: String) -> String { "\(name).tflite" }
}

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
    /// Свой порог для отдельных классов, по имени класса (как на Android). Например, Щ модель часто принимает
    /// за Ш, и с общим порогом правильную Щ почти не засчитывали. У старых моделей поля нет.
    public let class_thresholds: [String: Float]
    /// Сглаживание по времени: засчитать, когда из последних `vote_window` проверок не меньше `pass_votes`
    /// выше порога. Полей нет — как на Android: 2 проверки подряд (SessionConfig.passStreak).
    public let pass_votes: Int?
    public let vote_window: Int?

    public enum LabelsError: Error, Equatable { case wrongFormat(String) }

    private enum CodingKeys: String, CodingKey {
        case format_version, feature_dim, frames, resample, classes, no_event, threshold, pose_optional, class_thresholds
        case pass_votes, vote_window
    }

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
        class_thresholds = try c.decodeIfPresent([String: Float].self, forKey: .class_thresholds) ?? [:]
        pass_votes = try c.decodeIfPresent(Int.self, forKey: .pass_votes)
        vote_window = try c.decodeIfPresent(Int.self, forKey: .vote_window)
    }

    /// Порог для класса: свой, если задан, иначе общий (Android: ModelLabels.thresholdFor).
    public func thresholdFor(_ index: Int) -> Float {
        guard classes.indices.contains(index), let own = class_thresholds[classes[index]] else { return threshold }
        return own
    }

    /// Настройки решения для этой модели: кадры на входе, нужны ли плечи и (если заданы) голосование.
    public func sessionConfig(_ base: SessionConfig) -> SessionConfig {
        var c = base
        c.modelFrames = frames
        c.poseOptional = pose_optional
        if let votes = pass_votes, let window = vote_window, votes >= 1, window >= votes {
            c.passVotes = votes
            c.voteWindow = window
        }
        return c
    }

    public static func parse(_ data: Data) throws -> ModelLabels {
        let l = try JSONDecoder().decode(ModelLabels.self, from: data)
        guard l.format_version == FeatureFormat.version else { throw LabelsError.wrongFormat("модель для формата v\(l.format_version), а код для v\(FeatureFormat.version)") }
        guard l.feature_dim == FeatureFormat.dim else { throw LabelsError.wrongFormat("модель ждёт \(l.feature_dim) признаков") }
        guard l.resample == "nearest" else { throw LabelsError.wrongFormat("неизвестный способ приведения длины: \(l.resample)") }
        if l.pass_votes != nil || l.vote_window != nil {
            guard let v = l.pass_votes, let w = l.vote_window, v >= 1, w >= v else {
                throw LabelsError.wrongFormat("pass_votes и vote_window задаются вместе, 1 <= pass_votes <= vote_window")
            }
        }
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

    /// Какая модель проверяет жест: первая по порядку, у которой есть его класс (как на Android:
    /// буква «Я» и слово «я» различаются регистром). nil у модели — её labels.json не прочитался.
    /// Возвращает номер модели в списке и индекс класса или nil: тогда жест — тренировка без ИИ.
    public func pick(_ signId: String, _ models: [ModelLabels?], modelLanguage: String = "rsl") -> (model: Int, index: Int)? {
        for (m, labels) in models.enumerated() {
            if let labels, let i = classIndex(signId, labels, modelLanguage: modelLanguage) { return (m, i) }
        }
        return nil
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
