import PhotosUI
import SwiftUI

public enum PhotoImport {
    @MainActor
    public static func load(_ items: [PhotosPickerItem], into add: (PickedImage) -> Void) async {
        for item in items {
            guard let data = try? await item.loadTransferable(type: Data.self) else { continue }
            let jpeg = await Task.detached(priority: .userInitiated) { ImageReencoder.jpeg(from: data) }.value
            if let jpeg { add(PickedImage(data: jpeg)) }
        }
    }
}

struct PickedImagesStrip: View {
    let images: [PickedImage]
    let onRemove: (Int) -> Void

    var body: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(Array(images.enumerated()), id: \.offset) { index, image in
                    ZStack(alignment: .topTrailing) {
                        if let preview = UIImage(data: image.data) {
                            Image(uiImage: preview)
                                .resizable()
                                .scaledToFill()
                                .frame(width: 64, height: 64)
                                .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                                .accessibilityLabel("Wybrane zdjęcie \(index + 1)")
                        }
                        Button {
                            onRemove(index)
                        } label: {
                            Image(systemName: "xmark.circle.fill")
                                .symbolRenderingMode(.palette)
                                .foregroundStyle(.white, .black.opacity(0.6))
                                .frame(width: HejtoTheme.minTapTarget, height: HejtoTheme.minTapTarget, alignment: .topTrailing)
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel("Usuń zdjęcie \(index + 1)")
                    }
                }
            }
        }
    }
}
