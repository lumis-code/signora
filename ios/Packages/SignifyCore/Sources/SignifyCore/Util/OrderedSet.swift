/// Множество с порядком добавления (как linkedSetOf в Kotlin).
public struct OrderedSet<E: Hashable>: Sequence {
    private(set) var items: [E] = []
    private var members: Set<E> = []
    public init() {}
    public var count: Int { items.count }
    public var isEmpty: Bool { items.isEmpty }
    public func contains(_ e: E) -> Bool { members.contains(e) }
    @discardableResult public mutating func insert(_ e: E) -> Bool {
        guard members.insert(e).inserted else { return false }
        items.append(e); return true
    }
    public mutating func remove(_ e: E) {
        guard members.remove(e) != nil else { return }
        items.removeAll { $0 == e }
    }
    public func makeIterator() -> IndexingIterator<[E]> { items.makeIterator() }
    public var asSet: Set<E> { members }
}
