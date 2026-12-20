// Небольшие помощники, чтобы код читался так же, как Kotlin-оригинал.

extension Array {
    /// `distinctBy`: первый элемент с каждым ключом, порядок сохраняется.
    public func distinct<K: Hashable>(by key: (Element) -> K) -> [Element] {
        var seen = Set<K>()
        return filter { seen.insert(key($0)).inserted }
    }

    /// `groupBy` с порядком групп по первому появлению (как LinkedHashMap в Kotlin).
    public func orderedGroups<K: Hashable>(by key: (Element) -> K) -> [(key: K, values: [Element])] {
        var index = [K: Int]()
        var out = [(key: K, values: [Element])]()
        for e in self {
            let k = key(e)
            if let i = index[k] { out[i].values.append(e) } else { index[k] = out.count; out.append((k, [e])) }
        }
        return out
    }

    /// `getOrNull`.
    public func at(_ i: Int) -> Element? { i >= 0 && i < count ? self[i] : nil }

    /// Сдвиг по кругу: элемент `(i + by) % size` встаёт на место `i`.
    public func rotated(by: Int) -> [Element] {
        isEmpty ? self : indices.map { self[($0 + by) % count] }
    }

    /// `drop(1) + first()`.
    public func shiftedByOne() -> [Element] { isEmpty ? self : Array(dropFirst()) + [self[0]] }
}

extension Array where Element: Hashable {
    /// `distinct()`.
    public func distinctElements() -> [Element] { distinct { $0 } }
}

extension String {
    public func removingSuffix(_ s: String) -> String { hasSuffix(s) ? String(dropLast(s.count)) : self }
}
