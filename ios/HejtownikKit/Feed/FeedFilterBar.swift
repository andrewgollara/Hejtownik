import SwiftUI

struct FeedFilterBar: View {
    let sorting: FeedSorting
    let period: FeedPeriod
    let showsPeriod: Bool
    let tags: [String]
    let onSorting: (FeedSorting) -> Void
    let onPeriod: (FeedPeriod) -> Void
    let onClearTags: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            chipRow(FeedSorting.allCases, selected: sorting, title: { $0.title }, onSelect: onSorting)
                .accessibilityLabel("Sortowanie")
            if showsPeriod {
                chipRow(FeedPeriod.allCases, selected: period, title: { $0.title }, onSelect: onPeriod)
                    .accessibilityLabel("Okres")
            }
            if !tags.isEmpty {
                HStack(spacing: 8) {
                    ForEach(tags, id: \.self) { tag in
                        Text("#\(tag)")
                            .font(.footnote.weight(.semibold))
                            .foregroundStyle(HejtoTheme.brand)
                    }
                    Button("Wyczyść", action: onClearTags)
                        .buttonStyle(.glass)
                        .controlSize(.small)
                        .accessibilityLabel("Wyczyść filtr tagów")
                }
                .padding(.horizontal, HejtoTheme.sideMargin)
            }
        }
        .padding(.vertical, 8)
    }

    private func chipRow<Option: Hashable>(
        _ options: [Option],
        selected: Option,
        title: @escaping (Option) -> String,
        onSelect: @escaping (Option) -> Void
    ) -> some View {
        GlassEffectContainer(spacing: 8) {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(options, id: \.self) { option in
                        FilterChip(title: title(option), selected: option == selected) { onSelect(option) }
                    }
                }
                .padding(.horizontal, HejtoTheme.sideMargin)
            }
        }
    }
}

struct FilterChip: View {
    let title: String
    let selected: Bool
    let action: () -> Void

    var body: some View {
        Group {
            if selected {
                Button(title, action: action)
                    .buttonStyle(.glassProminent)
                    .tint(HejtoTheme.brand)
            } else {
                Button(title, action: action)
                    .buttonStyle(.glass)
            }
        }
        .controlSize(.small)
        .accessibilityAddTraits(selected ? .isSelected : [])
    }
}
