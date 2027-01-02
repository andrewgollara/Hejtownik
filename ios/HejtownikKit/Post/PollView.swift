import SwiftUI

struct PollView: View {
    let poll: PollInfo
    let onVote: (Int) -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            if !poll.title.isEmpty {
                Text(TextCleanup.cleanExcerpt(poll.title))
                    .font(.headline)
                    .fixedSize(horizontal: false, vertical: true)
            }
            ForEach(poll.options, id: \.num) { option in
                if poll.showsResults {
                    resultRow(option)
                } else {
                    voteRow(option)
                }
            }
            Text(PolishPlural.votes(poll.totalVotes))
                .font(.caption)
                .foregroundStyle(.secondary)
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(HejtoTheme.cardBackground, in: RoundedRectangle(cornerRadius: HejtoTheme.cardCornerRadius, style: .continuous))
        .accessibilityElement(children: .contain)
    }

    private func voteRow(_ option: PollOptionInfo) -> some View {
        Button {
            onVote(option.num)
        } label: {
            Text(option.title)
                .font(.subheadline)
                .foregroundStyle(.primary)
                .multilineTextAlignment(.leading)
                .frame(maxWidth: .infinity, minHeight: HejtoTheme.minTapTarget, alignment: .leading)
                .padding(.horizontal, 12)
                .background(HejtoTheme.subtleFill, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
        }
        .buttonStyle(.plain)
        .accessibilityLabel("Zagłosuj: \(option.title)")
    }

    private func resultRow(_ option: PollOptionInfo) -> some View {
        let share = poll.share(of: option)
        let chosen = poll.userVote == option.num
        return HStack(spacing: 8) {
            Text(option.title)
                .font(.subheadline.weight(chosen ? .semibold : .regular))
                .multilineTextAlignment(.leading)
            Spacer(minLength: 8)
            Text("\(Int((share * 100).rounded()))%")
                .font(.subheadline.weight(.semibold))
        }
        .padding(.horizontal, 12)
        .frame(maxWidth: .infinity, minHeight: HejtoTheme.minTapTarget, alignment: .leading)
        .background(alignment: .leading) {
            GeometryReader { proxy in
                Rectangle()
                    .fill(HejtoTheme.brand.opacity(chosen ? 0.35 : 0.18))
                    .frame(width: proxy.size.width * share)
            }
        }
        .background(HejtoTheme.subtleFill)
        .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
        .accessibilityElement(children: .combine)
        .accessibilityValue(chosen ? "Twój głos, \(PolishPlural.votes(option.numVotes))" : PolishPlural.votes(option.numVotes))
    }
}
