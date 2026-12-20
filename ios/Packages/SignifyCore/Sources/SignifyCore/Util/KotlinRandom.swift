/// Точная копия `kotlin.random.Random(seed)` (алгоритм XorWow из стандартной библиотеки Kotlin).
///
/// Зачем: на Android порядок заданий и вариантов задаётся зерном. С тем же генератором
/// iOS перемешивает урок ровно так же, и это проверяют «золотые» тесты.
public struct KotlinRandom {
    private var x: Int32, y: Int32, z: Int32, w: Int32, v: Int32, addend: Int32

    /// `Random(seed: Long)` в Kotlin = `XorWowRandom(seed.toInt(), seed.shr(32).toInt())`.
    public init(seed: Int64) {
        let s1 = Int32(truncatingIfNeeded: seed)
        let s2 = Int32(truncatingIfNeeded: seed >> 32)
        x = s1; y = s2; z = 0; w = 0; v = ~s1
        addend = (s1 << 10) ^ Int32(bitPattern: UInt32(bitPattern: s2) >> 4)
        precondition((x | y | z | w | v) != 0, "Initial state must have at least one non-zero element.")
        for _ in 0..<64 { _ = nextInt() }
    }

    public mutating func nextInt() -> Int32 {
        var t = x
        t = t ^ Int32(bitPattern: UInt32(bitPattern: t) >> 2)
        x = y
        y = z
        z = w
        let v0 = v
        w = v0
        t = (t ^ (t << 1)) ^ v0 ^ (v0 << 4)
        v = t
        addend = addend &+ 362437
        return t &+ addend
    }

    private mutating func nextBits(_ bitCount: Int32) -> Int32 {
        let r = nextInt()
        // takeUpperBits: ushr(32 - bitCount) and (-bitCount).shr(31)
        let shifted = Int32(bitPattern: UInt32(bitPattern: r) >> UInt32(32 - bitCount))
        return shifted & ((-bitCount) >> 31)
    }

    /// `nextInt(until)`: число от 0 до until-1, как в Kotlin.
    public mutating func nextInt(_ until: Int) -> Int {
        let n = Int32(until)
        precondition(n > 0, "until must be positive")
        if n & -n == n {
            let bitCount = Int32(31 - n.leadingZeroBitCount)
            return Int(nextBits(bitCount))
        }
        var v: Int32
        var bits: Int32
        repeat {
            bits = Int32(bitPattern: UInt32(bitPattern: nextInt()) >> 1)
            v = bits % n
        } while bits &- v &+ (n - 1) < 0
        return Int(v)
    }
}

extension Array {
    /// `shuffled(random)` из Kotlin: Фишер–Йейтс от последнего элемента к первому.
    public func kotlinShuffled(_ rng: inout KotlinRandom) -> [Element] {
        var a = self
        if a.count < 2 { return a }
        for i in stride(from: a.count - 1, through: 1, by: -1) {
            let j = rng.nextInt(i + 1)
            a.swapAt(i, j)
        }
        return a
    }
}
