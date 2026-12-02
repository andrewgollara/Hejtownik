import SwiftUI

public struct ComposeView: View {
    @State private var model: ComposeModel
    @Environment(\.dismiss) private var dismiss
    @State private var pickingCommunity = false

    public init(model: ComposeModel) {
        _model = State(initialValue: model)
    }

    public var body: some View {
        NavigationStack {
            Form {
                Section {
                    Button {
                        pickingCommunity = true
                    } label: {
                        HStack {
                            Text("Społeczność")
                                .foregroundStyle(.primary)
                            Spacer()
                            Text(model.community?.name ?? "Wybierz")
                                .foregroundStyle(.secondary)
                        }
                    }
                    Picker("Rodzaj wpisu", selection: $model.kind) {
                        Text("Wpis").tag(ComposeModel.Kind.discussion)
                        Text("Znalezisko").tag(ComposeModel.Kind.link)
                    }
                    .pickerStyle(.segmented)
                }
                if model.kind == .link {
                    Section {
                        TextField("Tytuł", text: $model.title)
                        TextField("Adres (https://…)", text: $model.link)
                            .keyboardType(.URL)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                    }
                }
                Section {
                    TextEditor(text: $model.content)
                        .frame(minHeight: 180)
                        .accessibilityLabel("Treść wpisu")
                } footer: {
                    Text("Tagi i wzmianki wpisz w treści: #tag, @użytkownik.")
                }
                Section {
                    Toggle("Treści 18+", isOn: $model.nsfw)
                }
                if let hint = model.missing {
                    Section {
                        Text(hint)
                            .font(.footnote)
                            .foregroundStyle(.secondary)
                    }
                }
                if case .failed(let error) = model.phase {
                    Section {
                        Text(error == .unauthorized ? "Zaloguj się, żeby publikować." : error.message)
                            .font(.footnote)
                            .foregroundStyle(.red)
                    }
                }
            }
            .navigationTitle("Nowy wpis")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Anuluj") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    if model.phase == .sending {
                        ProgressView()
                    } else {
                        Button("Opublikuj") {
                            model.dismissFailure()
                            model.send()
                        }
                        .disabled(!model.canSend)
                    }
                }
            }
            .sheet(isPresented: $pickingCommunity) {
                CommunityPicker(model: model, isPresented: $pickingCommunity)
            }
            .onChange(of: model.phase) { _, phase in
                if phase == .sent { dismiss() }
            }
        }
    }
}

struct CommunityPicker: View {
    let model: ComposeModel
    @Binding var isPresented: Bool

    var body: some View {
        @Bindable var bindable = model
        NavigationStack {
            List {
                if let error = model.communitiesError {
                    Text(error.message)
                        .foregroundStyle(.secondary)
                }
                ForEach(model.communities) { community in
                    Button {
                        model.community = community
                        isPresented = false
                    } label: {
                        HStack {
                            Text(community.name)
                                .foregroundStyle(.primary)
                            Spacer()
                            if model.community == community {
                                Image(systemName: "checkmark")
                            }
                        }
                    }
                }
            }
            .searchable(text: $bindable.communityQuery, prompt: "Szukaj społeczności")
            .onSubmit(of: .search) { model.loadCommunities() }
            .navigationTitle("Społeczność")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Zamknij") { isPresented = false }
                }
            }
            .task { model.loadCommunities() }
        }
    }
}
