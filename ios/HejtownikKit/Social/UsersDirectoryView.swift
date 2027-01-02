import SwiftUI

public struct UsersDirectoryView: View {
    @State private var model: UsersDirectoryModel
    private let onOpenProfile: (String) -> Void

    public init(model: UsersDirectoryModel, onOpenProfile: @escaping (String) -> Void) {
        _model = State(initialValue: model)
        self.onOpenProfile = onOpenProfile
    }

    public var body: some View {
        @Bindable var bindable = model
        List {
            Section {
                Picker("Kolejność", selection: $bindable.sortByName) {
                    Text("Najpopularniejsi").tag(false)
                    Text("Alfabetycznie").tag(true)
                }
                .pickerStyle(.segmented)
                .listRowBackground(Color.clear)
            }
            rows
        }
        .listStyle(.insetGrouped)
        .scrollContentBackground(.hidden)
        .background(HejtoTheme.screenBackground)
        .searchable(text: $bindable.query, prompt: "Szukaj osoby")
        .onSubmit(of: .search) { model.load() }
        .onChange(of: model.query) { _, text in
            if text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { model.load() }
        }
        .onChange(of: model.sortByName) { _, _ in model.load() }
        .navigationTitle("Użytkownicy")
        .navigationBarTitleDisplayMode(.inline)
        .task { if model.state == .idle { model.load() } }
    }

    @ViewBuilder private var rows: some View {
        switch model.state {
        case .idle, .loading:
            Section { ProgressView().frame(maxWidth: .infinity) }
        case .failed(let error):
            Section {
                Text(error.message)
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                Button("Spróbuj ponownie") { model.load() }
            }
        case .loaded:
            if model.users.isEmpty {
                Section { Text("Nikogo nie znaleziono.").foregroundStyle(.secondary) }
            } else {
                Section {
                    ForEach(model.users) { user in
                        Button { onOpenProfile(user.username) } label: { UserRow(user: user) }
                            .onAppear {
                                if user.id == model.users.last?.id { model.loadNext() }
                            }
                    }
                    if model.appending {
                        ProgressView().frame(maxWidth: .infinity)
                    } else if model.appendError != nil {
                        Button("Spróbuj ponownie") { model.retryNext() }
                    }
                }
            }
        }
    }
}
