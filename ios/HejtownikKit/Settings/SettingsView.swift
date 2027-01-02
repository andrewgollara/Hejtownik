import SwiftUI

public struct SettingsView: View {
    private let appearance: AppearanceModel
    private let username: String?
    private let onLogout: () -> Void
    @State private var confirmingLogout = false

    public init(appearance: AppearanceModel, username: String?, onLogout: @escaping () -> Void) {
        self.appearance = appearance
        self.username = username
        self.onLogout = onLogout
    }

    public var body: some View {
        Form {
            Section("Wygląd") {
                Picker("Motyw", selection: Binding(get: { appearance.choice }, set: { appearance.select($0) })) {
                    ForEach(AppearanceChoice.allCases, id: \.self) { choice in
                        Text(choice.title).tag(choice)
                    }
                }
            }
            Section("O aplikacji") {
                LabeledContent("Wersja", value: AppInfo.versionLabel)
                Link("Hejto.pl", destination: AppInfo.siteURL)
                NavigationLink("Licencje", value: AppRoute.licences)
            }
            Section {
                Text("Hejtownik jest nieoficjalnym klientem hejto.pl. Nie zbiera żadnych danych o Tobie: login, hasło i treści trafiają tylko do hejto.pl.")
                    .font(.footnote)
                    .foregroundStyle(.secondary)
            }
            if let username {
                Section {
                    Button("Wyloguj się (\(username))", role: .destructive) { confirmingLogout = true }
                }
            }
        }
        .scrollContentBackground(.hidden)
        .background(HejtoTheme.screenBackground)
        .navigationTitle("Ustawienia")
        .navigationBarTitleDisplayMode(.inline)
        .confirmationDialog("Wylogować się?", isPresented: $confirmingLogout, titleVisibility: .visible) {
            Button("Wyloguj się", role: .destructive, action: onLogout)
        }
    }
}

public struct LicencesView: View {
    public init() {}

    public var body: some View {
        List(OpenSourceNotice.all) { notice in
            if let url = URL(string: notice.url) {
                Link(destination: url) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(notice.name)
                            .foregroundStyle(.primary)
                        Text(notice.licence)
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                }
            }
        }
        .scrollContentBackground(.hidden)
        .background(HejtoTheme.screenBackground)
        .navigationTitle("Licencje")
        .navigationBarTitleDisplayMode(.inline)
    }
}

enum AppInfo {
    static let siteURL = URL(string: "https://www.hejto.pl/")!

    static var versionLabel: String {
        let info = Bundle.main.infoDictionary
        let name = info?["CFBundleShortVersionString"] as? String ?? "–"
        let build = info?["CFBundleVersion"] as? String
        guard let build, !build.isEmpty else { return name }
        return "\(name) (\(build))"
    }
}
