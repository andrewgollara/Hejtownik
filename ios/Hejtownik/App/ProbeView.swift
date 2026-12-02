import SwiftUI

struct ProbeView: View {
    @State private var result = "Keychain: sprawdzanie…"

    var body: some View {
        Text(result)
            .padding()
            .task {
                let ok = await KeychainProbe.run()
                KeychainProbe.report(ok)
                result = ok ? "Keychain: OK" : "Keychain: błąd"
                try? await Task.sleep(for: .seconds(1))
                exit(ok ? 0 : 1)
            }
    }
}
