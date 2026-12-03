// swift-tools-version:5.10
// ОБЩИЙ КОНТРАКТ (Ассем и Алихан): интерфейс SignRecognizer для iOS. См. docs/contracts/sign-recognizer-swift.md.
import PackageDescription

let package = Package(
    name: "RecognitionAPI",
    platforms: [.iOS(.v17), .macOS(.v14)],
    products: [.library(name: "RecognitionAPI", targets: ["RecognitionAPI"])],
    targets: [
        .target(name: "RecognitionAPI"),
        .testTarget(name: "RecognitionAPITests", dependencies: ["RecognitionAPI"]),
    ]
)
