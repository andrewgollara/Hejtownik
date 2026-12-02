import Foundation

public enum TextCleanup {

    private static let invisible: Set<Unicode.Scalar> = ["\u{FEFF}", "\u{200B}", "\u{2060}"]

    private static let named: [String: UInt32] = [
        "amp": 0x26, "lt": 0x3C, "gt": 0x3E, "quot": 0x22, "apos": 0x27, "nbsp": 0xA0,
        "hellip": 0x2026, "ndash": 0x2013, "mdash": 0x2014, "bdquo": 0x201E, "ldquo": 0x201C,
        "rdquo": 0x201D, "laquo": 0xAB, "raquo": 0xBB,
    ]

    public static func stripInvisibleChars(_ text: String) -> String {
        var result = ""
        result.unicodeScalars.append(contentsOf: text.unicodeScalars.filter { !invisible.contains($0) })
        return result
    }

    public static func cleanExcerpt(_ raw: String) -> String {
        stripInvisibleChars(decodeBasicHTMLEntities(raw))
    }

    public static func decodeBasicHTMLEntities(_ text: String) -> String {
        guard text.contains("&") else { return text }
        let scalars = Array(text.unicodeScalars)
        var result = ""
        var i = 0
        while i < scalars.count {
            if scalars[i] == "&", let (decoded, consumed) = entity(at: i, in: scalars) {
                result.unicodeScalars.append(decoded)
                i += consumed
            } else {
                result.unicodeScalars.append(scalars[i])
                i += 1
            }
        }
        return result
    }

    private static func entity(at start: Int, in scalars: [Unicode.Scalar]) -> (Unicode.Scalar, Int)? {
        let limit = min(scalars.count, start + 10)
        var end = start + 1
        while end < limit, scalars[end] != ";" { end += 1 }
        guard end < limit, scalars[end] == ";" else { return nil }
        var body = ""
        body.unicodeScalars.append(contentsOf: scalars[(start + 1)..<end])
        guard !body.isEmpty else { return nil }
        let codePoint: UInt32?
        if body.hasPrefix("#x") || body.hasPrefix("#X") {
            let hex = body.dropFirst(2)
            codePoint = (1...6).contains(hex.count) ? UInt32(hex, radix: 16) : nil
        } else if body.hasPrefix("#") {
            let decimal = body.dropFirst(1)
            codePoint = (1...7).contains(decimal.count) && decimal.allSatisfy({ $0.isASCII && $0.isNumber }) ? UInt32(decimal) : nil
        } else {
            codePoint = (2...8).contains(body.count) && body.allSatisfy({ $0.isASCII && $0.isLetter }) ? named[body] : nil
        }

        guard let value = codePoint, value >= 1, let scalar = Unicode.Scalar(value) else { return nil }
        return (scalar, end - start + 1)
    }
}
