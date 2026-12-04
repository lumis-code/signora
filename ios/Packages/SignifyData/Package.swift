// swift-tools-version:5.10
// SignifyData: хранение прогресса на телефоне (журналы, как Room на Android) и настройки.
// Логика репозиториев — чистый Swift (тесты на Linux). SwiftData-хранилище собирается только на Apple.
import PackageDescription

let package = Package(
    name: "SignifyData",
    platforms: [.iOS("16.2"), .macOS(.v14)],
    products: [.library(name: "SignifyData", targets: ["SignifyData"])],
    dependencies: [.package(path: "../SignifyCore")],
    targets: [
        .target(name: "SignifyData", dependencies: ["SignifyCore"]),
        .testTarget(name: "SignifyDataTests", dependencies: ["SignifyData"]),
    ]
)
