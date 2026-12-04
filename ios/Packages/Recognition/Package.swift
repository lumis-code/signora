// swift-tools-version:5.10
// Зона Алихана: распознавание жестов на iOS (MediaPipe + TFLite).
// RecognitionCore — чистый Swift (признаки, окно и решение): собирается и тестируется на Linux.
import PackageDescription

let package = Package(
    name: "Recognition",
    platforms: [.iOS("16.2"), .macOS(.v14)],
    products: [.library(name: "Recognition", targets: ["Recognition"])],
    dependencies: [.package(path: "../RecognitionAPI")],
    targets: [
        .target(name: "RecognitionCore", dependencies: ["RecognitionAPI"]),
        .target(name: "Recognition", dependencies: ["RecognitionAPI", "RecognitionCore"]),
        .testTarget(name: "RecognitionCoreTests", dependencies: ["RecognitionCore", "RecognitionAPI"]),
    ]
)
