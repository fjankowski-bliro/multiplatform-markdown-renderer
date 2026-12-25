import Foundation
import Markdown

// Kotlin can only call Objective-C, so this passes the tree on as plain objects. They are declared again in
// src/nativeInterop/cinterop/SwiftMarkdownBridge.def, so keep both in step.

@objc(MDRNode)
public final class Node: NSObject {
    @objc public let type: String
    /// UTF-16 offsets in the source, or -1 as the parser doesn't know the position of some nodes
    @objc public let start: Int
    @objc public let end: Int
    /// The content of nodes without children, or the destination of links and images
    @objc public let text: String?
    /// The level of headings, the first number of ordered lists, or whether a task is checked (1) or not (0), -1 if it's no task
    @objc public let number: Int
    @objc public let children: [Node]

    init(type: String, range: (Int, Int)?, text: String?, number: Int, children: [Node]) {
        self.type = type
        start = range?.0 ?? -1
        end = range?.1 ?? -1
        self.text = text
        self.number = number
        self.children = children
    }
}

@objc(MDRParser)
public final class Parser: NSObject {
    /// - Parameter maxDepth: Nodes in more than this many others have no children.
    @objc public static func parse(_ content: String, maxDepth: Int) -> Node {
        // The parser is recursive, which needs more than the 512 KB that background threads have. Freeing its tree
        // is recursive, too, so nothing of it may leave the thread.
        nonisolated(unsafe) var result: Node?
        let done = DispatchSemaphore(value: 0)
        let thread = Thread {
            autoreleasepool {
                let document = Document(parsing: content, options: [.disableSmartOpts])
                result = Converter(content, maxDepth: maxDepth).node(document, depth: 0)
            }
            done.signal()
        }
        thread.stackSize = 128 << 20
        thread.qualityOfService = Thread.current.qualityOfService
        thread.start()
        done.wait()
        return result!
    }
}

private struct Converter {
    private let bytes: [UInt8]
    /// The UTF-16 offset of every UTF-8 byte
    private var offsets: [Int] = []
    /// The first byte of every line
    private var lines = [0]
    private let maxDepth: Int

    init(_ source: String, maxDepth: Int) {
        self.maxDepth = maxDepth
        bytes = Array(source.utf8)
        offsets.reserveCapacity(bytes.count + 1)
        var offset = 0
        var previous: UInt8 = 0
        for byte in bytes {
            // A line also ends with a single carriage return
            if previous == 10 || previous == 13 && byte != 10 { lines.append(offsets.count) }
            offsets.append(offset)
            // Count each character once, at its first byte. Only those with four bytes have two UTF-16 units.
            if byte & 0xC0 != 0x80 { offset += byte >= 0xF0 ? 2 : 1 }
            previous = byte
        }
        offsets.append(offset)
    }

    /// - Parameter block: The start of the block with the text at `location`. The parser removes the indentation and quote markers
    ///   of each line, but expects all lines of a block to have as many as the first one.
    private func offset(_ location: SourceLocation, in block: SourceLocation?) -> Int {
        guard location.line <= lines.count else { return offsets.last! }
        let line = lines[location.line - 1]
        var index = line + location.column - 1
        if let block, location.line > block.line {
            let end = location.line < lines.count ? lines[location.line] : bytes.count
            let prefix = bytes[line..<end].prefix { $0 == 32 || $0 == 9 || $0 == 62 }.count
            index += prefix - (block.column - 1)
        }
        return offsets[max(line, min(index, offsets.count - 1))]
    }

    func node(_ markup: any Markup, depth: Int, block: SourceLocation? = nil) -> Node {
        var text: String?
        var number = -1
        switch markup {
        case let node as Heading: number = node.level
        case let node as OrderedList: number = Int(clamping: node.startIndex)
        case let node as ListItem: number = node.checkbox.map { $0 == .checked ? 1 : 0 } ?? -1
        case let node as CodeBlock: text = node.code
        case let node as HTMLBlock: text = node.rawHTML
        case let node as Text: text = node.string
        case let node as InlineCode: text = node.code
        case let node as InlineHTML: text = node.rawHTML
        case let node as Link: text = node.destination
        case let node as Image: text = node.source
        default: break
        }
        let isTextBlock = markup is Paragraph || markup is Heading
        let childBlock = isTextBlock ? markup.range?.lowerBound : block
        return Node(
            type: String(describing: Swift.type(of: markup)),
            range: markup.range.map { (offset($0.lowerBound, in: block), offset($0.upperBound, in: block)) },
            text: text,
            number: number,
            children: depth > maxDepth ? [] : markup.children.map { node($0, depth: depth + 1, block: childBlock) }
        )
    }
}
