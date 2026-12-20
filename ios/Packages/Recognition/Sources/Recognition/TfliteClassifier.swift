import Foundation
import RecognitionCore
import TensorFlowLiteC

// Перенос Android TfliteClassifier.kt: модель жестов. Вход (1, frames, 204), выход вероятности классов.

public enum RecognitionError: Error, CustomStringConvertible {
    case missingResource(String)
    case tflite(String)
    public var description: String {
        switch self {
        case .missingResource(let n): return "нет файла \(n)"
        case .tflite(let m): return "TFLite: \(m)"
        }
    }
}

public final class TfliteClassifier: Classifier {
    private let model: OpaquePointer
    private let options: OpaquePointer
    private let interpreter: OpaquePointer
    private let frames: Int
    private let numClasses: Int

    public init(modelURL: URL, frames: Int, numClasses: Int, threads: Int32 = 2) throws {
        guard let m = TfLiteModelCreateFromFile(modelURL.path) else { throw RecognitionError.tflite("не открыть \(modelURL.lastPathComponent)") }
        guard let o = TfLiteInterpreterOptionsCreate() else { TfLiteModelDelete(m); throw RecognitionError.tflite("нет options") }
        TfLiteInterpreterOptionsSetNumThreads(o, threads)
        guard let i = TfLiteInterpreterCreate(m, o) else {
            TfLiteInterpreterOptionsDelete(o); TfLiteModelDelete(m)
            throw RecognitionError.tflite("интерпретатор не создан")
        }
        model = m; options = o; interpreter = i
        self.frames = frames; self.numClasses = numClasses
        var shape: [Int32] = [1, Int32(frames), Int32(FeatureFormat.dim)]
        guard TfLiteInterpreterResizeInputTensor(i, 0, &shape, 3) == kTfLiteOk,
              TfLiteInterpreterAllocateTensors(i) == kTfLiteOk else { throw RecognitionError.tflite("не выделить память под вход") }
        guard let out = TfLiteInterpreterGetOutputTensor(i, 0), TfLiteTensorByteSize(out) == numClasses * MemoryLayout<Float>.size else {
            throw RecognitionError.tflite("выход модели не \(numClasses) классов")
        }
    }

    deinit {
        TfLiteInterpreterDelete(interpreter)
        TfLiteInterpreterOptionsDelete(options)
        TfLiteModelDelete(model)
    }

    public func predict(_ window: [[Float]]) -> [Float] {
        precondition(window.count == frames, "окно должно быть \(frames) кадров")
        var flat = [Float](); flat.reserveCapacity(frames * FeatureFormat.dim)
        for f in window { flat += f }
        guard let input = TfLiteInterpreterGetInputTensor(interpreter, 0) else { return [Float](repeating: 0, count: numClasses) }
        let copied = flat.withUnsafeBytes { TfLiteTensorCopyFromBuffer(input, $0.baseAddress, $0.count) }
        guard copied == kTfLiteOk, TfLiteInterpreterInvoke(interpreter) == kTfLiteOk,
              let output = TfLiteInterpreterGetOutputTensor(interpreter, 0) else { return [Float](repeating: 0, count: numClasses) }
        var probs = [Float](repeating: 0, count: numClasses)
        _ = probs.withUnsafeMutableBytes { TfLiteTensorCopyToBuffer(output, $0.baseAddress, $0.count) }
        return probs
    }
}
