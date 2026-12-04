// swift-tools-version:5.10
// Зона Алихана: распознавание жестов на iOS (MediaPipe + TFLite). Пока только заготовка.
import PackageDescription

let package = Package(
    name: "Recognition",
    platforms: [.iOS("16.2"), .macOS(.v14)],
    products: [.library(name: "Recognition", targets: ["Recognition"])],
    dependencies: [.package(path: "../RecognitionAPI")],
    targets: [.target(name: "Recognition", dependencies: ["RecognitionAPI"])]
)
