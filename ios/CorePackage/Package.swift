// swift-tools-version: 5.9
import PackageDescription

let package = Package(
    name: "HejtownikCore",
    platforms: [.iOS("26.0")],
    products: [
        .library(name: "HejtownikCore", targets: ["HejtownikCore"]),
    ],
    targets: [
        .binaryTarget(name: "HejtownikCore", path: "HejtownikCore.xcframework"),
    ]
)
