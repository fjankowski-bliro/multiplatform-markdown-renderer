// swift-tools-version:6.2
import PackageDescription

let package = Package(
    name: "SwiftMarkdownBridge",
    platforms: [.iOS(.v15), .macOS(.v12)],
    products: [.library(name: "SwiftMarkdownBridge", type: .static, targets: ["SwiftMarkdownBridge"])],
    dependencies: [.package(url: "https://github.com/swiftlang/swift-markdown.git", exact: "0.9.0")],
    targets: [.target(name: "SwiftMarkdownBridge", dependencies: [.product(name: "Markdown", package: "swift-markdown")])]
)
