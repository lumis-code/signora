// swift-tools-version:5.10
import PackageDescription

// RecognitionCore — чистая логика (признаки, окно, решение). Собирается везде, тесты идут на Linux.
// Recognition — настоящий распознаватель на iPhone: MediaPipe Tasks + TFLite. Только на Mac/Xcode,
// перед сборкой нужен `bash ios/tools/fetch-recognition-deps.sh` (TFLite и модели, точные версии + SHA-256).

var products: [Product] = [.library(name: "RecognitionCore", targets: ["RecognitionCore"])]
var dependencies: [Package.Dependency] = [.package(path: "../RecognitionAPI")]
var targets: [Target] = [
    .target(name: "RecognitionCore", dependencies: ["RecognitionAPI"]),
    .testTarget(name: "RecognitionCoreTests", dependencies: ["RecognitionCore", "RecognitionAPI"]),
]

#if os(macOS)
// MediaPipe Tasks iOS 1.2.3 — та же версия, что на Android (gradle/libs.versions.toml: mediapipeTasks).
// Ревизия = тег v1.2.3. По версии (exact:) SPM пакет не возьмёт: в нём unsafeFlags (-all_load).
dependencies.append(.package(url: "https://github.com/google-ai-edge/mediapipe.git",
                             revision: "1b9800ed7baddd397b888eaaaf0c841fe0358241"))
products.append(.library(name: "Recognition", targets: ["Recognition"]))
targets += [
    .binaryTarget(name: "TensorFlowLiteC", path: "Vendor/TensorFlowLiteC.xcframework"),
    .target(
        name: "Recognition",
        dependencies: [
            "RecognitionAPI", "RecognitionCore", "TensorFlowLiteC",
            .product(name: "MediaPipeTasksVision", package: "mediapipe"),
        ],
        resources: [.copy("Models")],
        linkerSettings: [.linkedLibrary("c++")]
    ),
    .testTarget(name: "RecognitionTests", dependencies: ["Recognition", "RecognitionCore", "RecognitionAPI"],
                resources: [.copy("model_golden_alphabet_v2.json")]),
]
#endif

let package = Package(
    name: "Recognition",
    platforms: [.iOS("16.2"), .macOS(.v14)],
    products: products,
    dependencies: dependencies,
    targets: targets
)
