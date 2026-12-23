// swift-tools-version: 5.9
import PackageDescription

let package = Package(
    name: "Tattempo",
    platforms: [.iOS(.v15)],
    products: [.library(name: "Tattempo", targets: ["Tattempo"])],
    targets: [
        .target(name: "Tattempo"),
        .target(name: "TattempoBridge", dependencies: ["Tattempo"], path: "bridge/ios"),
        .testTarget(name: "TattempoTests", dependencies: ["Tattempo", "TattempoBridge"], resources: [.copy("Fixtures")])
    ]
)
