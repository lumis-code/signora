// swift-tools-version:5.10
// SignifyCore: вся логика обучения без UI. Собирается и тестируется на macOS, Linux и Windows.
import PackageDescription

let package = Package(
    name: "SignifyCore",
    platforms: [.iOS("16.2"), .macOS(.v14)],
    products: [.library(name: "SignifyCore", targets: ["SignifyCore"])],
    targets: [
        .target(name: "SignifyCore"),
        .testTarget(name: "SignifyCoreTests", dependencies: ["SignifyCore"], resources: [.copy("Golden")]),
    ]
)
