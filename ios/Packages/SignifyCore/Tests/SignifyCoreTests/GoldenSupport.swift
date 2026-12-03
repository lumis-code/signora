import Foundation
import XCTest
@testable import SignifyCore

/// JSON-значение для точного сравнения с «золотыми» файлами из Android-кода.
indirect enum J: Equatable, Decodable, CustomStringConvertible {
    case null, bool(Bool), int(Int64), double(Double), str(String), arr([J]), obj([String: J])

    init(from decoder: Decoder) throws {
        let c = try decoder.singleValueContainer()
        if c.decodeNil() { self = .null }
        else if let b = try? c.decode(Bool.self) { self = .bool(b) }
        else if let i = try? c.decode(Int64.self) { self = .int(i) }
        else if let d = try? c.decode(Double.self) { self = .double(d) }
        else if let s = try? c.decode(String.self) { self = .str(s) }
        else if let a = try? c.decode([J].self) { self = .arr(a) }
        else { self = .obj(try c.decode([String: J].self)) }
    }

    subscript(_ k: String) -> J { if case .obj(let o) = self { return o[k] ?? .null }; return .null }
    subscript(_ i: Int) -> J { if case .arr(let a) = self, i < a.count { return a[i] }; return .null }
    var array: [J] { if case .arr(let a) = self { return a }; return [] }
    var object: [String: J] { if case .obj(let o) = self { return o }; return [:] }
    var string: String? { if case .str(let s) = self { return s }; return nil }
    var int: Int? { if case .int(let i) = self { return Int(i) }; return nil }
    var bool: Bool? { if case .bool(let b) = self { return b }; return nil }
    var strings: [String] { array.compactMap(\.string) }

    var description: String {
        switch self {
        case .null: "null"
        case .bool(let b): "\(b)"
        case .int(let i): "\(i)"
        case .double(let d): "\(d)"
        case .str(let s): "\"\(s)\""
        case .arr(let a): "[" + a.map(\.description).joined(separator: ",") + "]"
        case .obj(let o): "{" + o.keys.sorted().map { "\"\($0)\":\(o[$0]!)" }.joined(separator: ",") + "}"
        }
    }
}

extension J: ExpressibleByStringLiteral, ExpressibleByIntegerLiteral, ExpressibleByBooleanLiteral, ExpressibleByNilLiteral {
    init(stringLiteral v: String) { self = .str(v) }
    init(integerLiteral v: Int) { self = .int(Int64(v)) }
    init(booleanLiteral v: Bool) { self = .bool(v) }
    init(nilLiteral: ()) { self = .null }
}

func s(_ v: String?) -> J { v.map(J.str) ?? .null }
func arr(_ v: [String]) -> J { .arr(v.map(J.str)) }
func num(_ v: Int) -> J { .int(Int64(v)) }
func pct(_ f: Float?) -> J { f.map { .int(Int64(($0 * 100).rounded())) } ?? .null }

/// Первое отличие двух значений (путь и оба значения) — чтобы ошибка теста была понятной.
func firstDiff(_ a: J, _ b: J, _ path: String = "$") -> String? {
    switch (a, b) {
    case (.obj(let x), .obj(let y)):
        for k in Set(x.keys).union(y.keys).sorted() { if let d = firstDiff(x[k] ?? .null, y[k] ?? .null, "\(path).\(k)") { return d } }
        return nil
    case (.arr(let x), .arr(let y)):
        for i in 0..<max(x.count, y.count) { if let d = firstDiff(x.at(i) ?? .null, y.at(i) ?? .null, "\(path)[\(i)]") { return d } }
        return nil
    default:
        return a == b ? nil : "\(path): ожидали \(a), получили \(b)"
    }
}

func assertSame(_ expected: J, _ actual: J, _ what: String, file: StaticString = #filePath, line: UInt = #line) {
    if let d = firstDiff(expected, actual) { XCTFail("\(what): \(d)", file: file, line: line) }
}

enum Repo {
    /// Корень репозитория (тесты лежат в ios/Packages/SignifyCore/Tests/SignifyCoreTests).
    static let root: URL = URL(fileURLWithPath: #filePath).deletingLastPathComponent()
        .deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent()

    static func golden(_ name: String) throws -> J {
        let url = URL(fileURLWithPath: #filePath).deletingLastPathComponent().appendingPathComponent("Golden/\(name)")
        return try JSONDecoder().decode(J.self, from: Data(contentsOf: url))
    }

    static func text(_ path: String) throws -> String { try String(contentsOf: root.appendingPathComponent(path), encoding: .utf8) }

    /// Контент так же, как его кладёт сборка iOS: настоящие уроки, словари и курс из репозитория.
    static var source: DirectoryContentSource {
        DirectoryContentSource(roots: ["lessons": root.appendingPathComponent("content/lessons"),
                                       "vocabulary": root.appendingPathComponent("content/vocabulary"),
                                       "mock": root.appendingPathComponent("app/src/main/assets/mock")])
    }
}

// MARK: кодирование, как в ios/tools/golden/GoldenExport.kt

func enc(_ e: Exercise) -> J {
    var o: [String: J] = ["type": .str(e.type), "signIds": arr(e.signIds), "itemIds": arr(e.itemIds), "graded": .bool(e.graded), "explanation": s(e.explanation)]
    switch e {
    case .watchLearn(let x): o["signId"] = .str(x.signId); o["video"] = .str(x.video); o["meaning"] = .str(x.meaning)
    case .recognize(let x): o["signId"] = .str(x.signId); o["video"] = .str(x.video); o["options"] = arr(x.options); o["answer"] = .str(x.answer); o["itemId"] = s(x.itemId)
    case .chooseSign(let x):
        o["prompt"] = .str(x.prompt); o["options"] = .arr(x.options.map { .obj(["signId": .str($0.signId), "video": .str($0.video)]) })
        o["answerSignId"] = .str(x.answerSignId); o["itemId"] = s(x.itemId)
    case .matchPairs(let x):
        o["pairs"] = .arr(x.pairs.map { .obj(["itemId": .str($0.itemId), "signId": .str($0.signId), "word": .str($0.word), "video": .str($0.video)]) })
        o["words"] = arr(x.words)
    case .trueFalse(let x):
        o["itemId"] = .str(x.itemId); o["signId"] = .str(x.signId); o["video"] = .str(x.video); o["answer"] = .str(x.answer); o["shown"] = .str(x.shown); o["alternatives"] = arr(x.alternatives)
    case .quickRound(let x):
        o["items"] = .arr(x.items.map { .obj(["itemId": .str($0.itemId), "signId": .str($0.signId), "video": .str($0.video), "options": arr($0.options), "answer": .str($0.answer)]) })
    case .recall(let x): o["signId"] = .str(x.signId); o["video"] = .str(x.video); o["prompt"] = .str(x.prompt)
    case .practice(let x):
        o["signId"] = .str(x.signId); o["video"] = .str(x.video); o["hint"] = s(x.hint); o["target"] = s(x.target)
        o["selfPractice"] = .bool(x.selfPractice); o["word"] = .bool(x.word); o["itemId"] = s(x.itemId)
    case .conversation(let x): o["title"] = .str(x.title); o["turns"] = num(x.turns.count)
    case .letterIntro(let x):
        o["cards"] = .arr(x.cards.map { .obj(["char": .str($0.char), "signId": .str($0.signId), "available": .bool($0.available), "video": s($0.video), "explanation": s($0.explanation)]) })
    case .wordIntro(let x):
        let c = x.card
        o["card"] = .obj(["id": .str(c.id), "word": .str(c.word), "translation": s(c.translation), "meaning": .str(c.meaning), "example": s(c.example),
                          "explanation": s(c.explanation), "status": .str(c.status.rawValue), "gestureValidated": .bool(c.gestureValidated),
                          "hasVideo": .bool(c.hasVideo), "video": s(c.video), "gestureExplanation": s(c.gestureExplanation)])
    case .materialPending(let x): o["char"] = .str(x.char); o["signId"] = .str(x.signId)
    }
    return .obj(o)
}

func enc(_ l: Lesson) -> J {
    var o: [String: J] = ["id": .str(l.id), "title": .str(l.title), "language": .str(l.language), "mock": .bool(l.mock),
                          "stages": arr(l.stages.map(\.rawValue)), "exercises": .arr(l.exercises.map(enc))]
    if let lv = l.level {
        o["level"] = .obj(["number": num(lv.number), "letters": .arr(lv.letters.map {
            .obj(["char": .str($0.char), "signId": .str($0.signId), "hasMaterial": .bool($0.hasMaterial), "recognizable": .bool($0.recognizable), "hasVideo": .bool($0.hasVideo)])
        })])
    }
    if let v = l.vocabulary {
        o["vocabulary"] = .obj(["number": num(v.number), "words": .arr(v.words.map { .obj(["id": .str($0.id), "word": .str($0.word), "isNew": .bool($0.isNew)]) })])
    }
    return .obj(o)
}

func enc(_ g: Grade) -> J {
    .obj(["correct": .bool(g.correct), "skipped": .bool(g.skipped), "score": pct(g.score), "correctAnswer": s(g.correctAnswer),
          "unchecked": .bool(g.unchecked), "fixedMistakes": num(g.fixedMistakes), "hints": arr(g.hints), "aiChecked": .bool(g.aiChecked),
          "wrongItemIds": g.wrongItemIds.map(arr) ?? .null])
}

// MARK: прохождение урока по тем же правилам, что в GoldenExport.kt

func counter() -> () -> Int64 { var t: Int64 = 1_700_000_000_000; return { t += 1500; return t } }

func answerFor(_ e: Exercise, wrong: Bool, step: Int) -> Answer {
    switch e {
    case .watchLearn, .letterIntro, .wordIntro, .materialPending: return .acknowledge
    case .recognize(let x): return .option(wrong ? (x.options.first { $0 != x.answer } ?? "?") : x.answer)
    case .chooseSign(let x): return .sign(wrong ? (x.options.first { $0.signId != x.answerSignId }?.signId ?? "?") : x.answerSignId)
    case .recall: return .selfReport(!wrong)
    case .practice(let x):
        if x.selfPractice && step % 4 == 3 { return .practiced }
        if step % 5 == 4 { return .skip }
        return .camera(CheckResult(recognized: !wrong, confidence: wrong ? 0.25 : 0.75, hints: wrong ? ["Подсказка"] : []))
    case .matchPairs(let x): return .items(wrongItemIds: wrong ? [x.pairs[0].itemId] : [])
    case .quickRound(let x): return .items(wrongItemIds: wrong ? [x.items[x.items.count - 1].itemId] : [])
    case .trueFalse(let x): return .yesNo(wrong ? !x.isMatch : x.isMatch)
    case .conversation: return .dialog(mistakes: wrong ? 1 : 0)
    }
}

func isWrong(_ policy: String, _ step: Int) -> Bool { policy == "every3" ? step % 3 == 1 : policy == "wrong" }

func playOut(_ s: LessonSession, _ policy: String, _ steps: inout [J]) {
    var step = 0
    while !s.isFinished && step < 1000 {
        let ex = s.current!
        let stage = s.currentStage
        let attempt = s.currentAttempt
        let retry = s.isRetryRound
        let g = s.answer(answerFor(ex, wrong: isWrong(policy, step), step: step))
        let canRetry = s.canRetryNow
        steps.append(.obj(["ex": enc(ex), "stage": SignifyCoreTests.s(stage?.rawValue), "attempt": num(attempt), "retry": .bool(retry),
                           "grade": enc(g), "xp": num(s.earnedXp), "done": num(s.done), "canRetry": .bool(canRetry)]))
        if canRetry && step % 2 == 0 { s.retryNow() } else { s.next() }
        step += 1
    }
}

func session(_ l: Lesson, seed: Int64, policy: String) -> J {
    var attempts = [Attempt]()
    let sess = LessonSession(source: l, seed: seed, clock: counter(), onAttempt: { attempts.append($0) })
    var steps = [J]()
    playOut(sess, policy, &steps)
    let r = sess.result()
    return .obj([
        "steps": .arr(steps),
        "attempts": .arr(attempts.map { .obj(["t": .int($0.timestampMs), "lessonId": .str($0.lessonId), "type": .str($0.exerciseType), "signId": s($0.signId),
                                              "correct": .bool($0.correct), "score": pct($0.score), "n": num($0.attemptNumber)]) }),
        "result": .obj([
            "lessonId": .str(r.lessonId), "xp": num(r.xp), "correctFirstTry": num(r.correctFirstTry), "graded": num(r.graded),
            "mistakes": .arr(r.mistakes.map(enc)), "newSignIds": arr(r.newSignIds), "startedAtMs": .int(r.startedAtMs), "finishedAtMs": .int(r.finishedAtMs),
            "mistakesCorrected": num(r.mistakesCorrected), "unresolved": .arr(r.unresolved.map(enc)), "solved": num(r.solved),
            "practised": arr(r.practisedSignIds.sorted()), "aiVerified": arr(r.aiVerifiedSignIds.sorted()),
            "letters": .arr(r.letters.map { .obj(["char": .str($0.char), "signId": .str($0.signId), "available": .bool($0.available), "questions": num($0.questions),
                                                  "correctFirstTry": num($0.correctFirstTry), "solved": num($0.solved), "practised": .bool($0.practised),
                                                  "aiVerified": .bool($0.aiVerified), "aiAttempted": .bool($0.aiAttempted)]) }),
            "words": .arr(r.words.map { .obj(["id": .str($0.id), "word": .str($0.word), "isNew": .bool($0.isNew), "questions": num($0.questions),
                                              "correctFirstTry": num($0.correctFirstTry), "needsPractice": .bool($0.needsPractice)]) }),
        ]),
    ])
}
