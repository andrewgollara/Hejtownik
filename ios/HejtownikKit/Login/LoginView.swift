import SwiftUI

public struct LoginView: View {
    private enum Field: Hashable {
        case username, password
    }

    @State private var model: LoginModel
    @FocusState private var focus: Field?
    private let onBrowseAsGuest: () -> Void

    public init(model: LoginModel, onBrowseAsGuest: @escaping () -> Void) {
        _model = State(initialValue: model)
        self.onBrowseAsGuest = onBrowseAsGuest
    }

    public var body: some View {
        ScrollView {
            VStack(spacing: 16) {
                BrandMark(size: 80)
                    .padding(.top, 32)
                Text("Zaloguj się do Hejto")
                    .font(.title2.bold())
                Text("Czytanie nie wymaga konta. Logowanie włącza polubienia i komentarze.")
                    .foregroundStyle(.secondary)
                    .multilineTextAlignment(.center)
                VStack(spacing: 12) {
                    TextField("Login", text: $model.username)
                        .textContentType(.username)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .submitLabel(.next)
                        .focused($focus, equals: .username)
                        .onSubmit { focus = .password }
                        .padding(14)
                        .background(HejtoTheme.cardBackground, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                    SecureField("Hasło", text: $model.password)
                        .textContentType(.password)
                        .submitLabel(.go)
                        .focused($focus, equals: .password)
                        .onSubmit { submit() }
                        .padding(14)
                        .background(HejtoTheme.cardBackground, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                    Toggle("Zapamiętaj hasło", isOn: $model.rememberPassword)
                        .tint(HejtoTheme.brand)
                }
                if let message = model.message {
                    Text(message.message)
                        .foregroundStyle(.red)
                        .multilineTextAlignment(.center)
                }
                Button(action: submit) {
                    HStack(spacing: 8) {
                        if model.isSubmitting {
                            ProgressView()
                        }
                        Text("Zaloguj się")
                    }
                    .frame(maxWidth: .infinity)
                }
                .buttonStyle(.glassProminent)
                .tint(HejtoTheme.brand)
                .controlSize(.large)
                .disabled(!model.canSubmit)
                Button("Przeglądaj bez logowania", action: onBrowseAsGuest)
                    .buttonStyle(.glass)
                    .controlSize(.large)
                Text("Hasło trafia tylko do hejto.pl. Z zapamiętanym hasłem aplikacja odnawia sesję sama.")
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                    .multilineTextAlignment(.center)
                    .padding(.top, 8)
            }
            .padding(24)
        }
        .background(HejtoTheme.screenBackground)
        .scrollDismissesKeyboard(.interactively)
    }

    private func submit() {
        guard model.canSubmit else { return }
        focus = nil
        Task { await model.submit() }
    }
}
