import UIKit

public enum ImageReencoder {
    public static let maxSide: CGFloat = 2_048
    public static let quality: CGFloat = 0.85

    public static func targetSize(for size: CGSize) -> CGSize {
        guard size.width > 0, size.height > 0 else { return .zero }
        let longest = max(size.width, size.height)
        guard longest > maxSide else { return CGSize(width: size.width.rounded(), height: size.height.rounded()) }
        let scale = maxSide / longest
        return CGSize(width: max(1, (size.width * scale).rounded()), height: max(1, (size.height * scale).rounded()))
    }

    public static func jpeg(from data: Data) -> Data? {
        guard let image = UIImage(data: data) else { return nil }
        let target = targetSize(for: image.size)
        guard target.width > 0, target.height > 0 else { return nil }
        let format = UIGraphicsImageRendererFormat.default()
        format.scale = 1
        format.opaque = true
        let renderer = UIGraphicsImageRenderer(size: target, format: format)
        let redrawn = renderer.image { context in
            UIColor.white.setFill()
            context.fill(CGRect(origin: .zero, size: target))
            image.draw(in: CGRect(origin: .zero, size: target))
        }
        return redrawn.jpegData(compressionQuality: quality)
    }
}
