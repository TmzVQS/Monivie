// swift-tools-version:5.9
import PackageDescription

let package = Package(
    name: "MoniKit",
    platforms: [.iOS(.v17), .macOS(.v14)],
    products: [.library(name: "MoniKit", targets: ["MoniKit"])],
    targets: [
        .target(name: "MoniKit"),
        .testTarget(name: "MoniKitTests", dependencies: ["MoniKit"]),
    ]
)
