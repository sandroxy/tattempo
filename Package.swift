// swift-tools-version: 5.9
import PackageDescription

let package = Package(
    name: "Tattempo",
    platforms: [.iOS(.v15)],
    products: [.library(name: "Tattempo", targets: ["Tattempo"])],
    targets: [
        .target(name: "Tattempo"),
        .testTarget(name: "TattempoTests", dependencies: ["Tattempo"], resources: [.copy("Fixtures")])
    ]
)
