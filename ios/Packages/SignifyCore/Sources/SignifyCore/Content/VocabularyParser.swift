import Foundation

// Порт data/content/VocabularyParser.kt: словарь главы (content/vocabulary).
// Битое слово пропускаем, не падаем. Незнакомый статус — DRAFT.
public enum VocabularyParser {
    public static func parse(_ text: String) throws -> VocabularyChapter {
        let o = try ContentParser.object(text)
        let words = ContentParser.arr(o, "words").compactMap { ($0 as? [String: Any]).flatMap(word) }.distinct { $0.id }
        let ids = Set(words.map(\.id))
        guard let id = str(o, "id") else { throw ContentError.invalid("нет id словаря") }
        let levels: [VocabularyLevel] = ContentParser.arr(o, "levels").compactMap { l in
            guard let lo = l as? [String: Any], let lid = str(lo, "id") else { return nil }
            return VocabularyLevel(id: lid, title: str(lo, "title") ?? "",
                                   wordIds: ContentParser.strings(lo, "words").filter { ids.contains($0) },
                                   review: lo["review"] as? Bool ?? false)
        }
        return VocabularyChapter(id: id, language: str(o, "language") ?? "rsl", title: str(o, "title") ?? "",
                                 version: o["version"] as? Int ?? 1, words: words, levels: levels)
    }

    private static func word(_ o: [String: Any]) -> VocabularyWord? {
        guard let id = str(o, "id"), let word = str(o, "word"), let meaning = str(o, "meaning") else { return nil }
        let gesture = o["gesture"] as? [String: Any]
        let media = o["media"] as? [String: Any]
        let recognition = o["recognition"] as? [String: Any]
        return VocabularyWord(
            id: id, word: word, translation: str(o, "translation"), category: str(o, "category") ?? "", meaning: meaning,
            example: str(o, "example"), explanation: str(o, "explanation"),
            status: str(o, "status").flatMap { ContentStatus(rawValue: $0) } ?? .draft,
            author: str(o, "author"), source: str(o, "source"),
            gesture: .init(signId: gesture.flatMap { str($0, "signId") }, explanation: gesture.flatMap { str($0, "explanation") },
                           validated: gesture?["validated"] as? Bool ?? false, validatedBy: gesture.flatMap { str($0, "validatedBy") }),
            media: .init(video: media.flatMap { str($0, "video") }, poster: media.flatMap { str($0, "poster") }, source: media.flatMap { str($0, "source") }),
            recognitionClassId: recognition.flatMap { str($0, "classId") },
            materials: ContentParser.arr(o, "materials").compactMap { m in
                guard let mo = m as? [String: Any], let title = str(mo, "title") else { return nil }
                return .init(type: str(mo, "type") ?? "note", title: title, ref: str(mo, "ref"))
            })
    }

    /// Строка, не пустая (как в Kotlin: null и пустые строки — «нет значения»).
    private static func str(_ o: [String: Any], _ key: String) -> String? {
        guard let s = o[key] as? String, !s.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return nil }
        return s
    }
}
