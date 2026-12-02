import Foundation
import HejtownikCore

final class ConsoleCoreLogger: NSObject, CoreLogger {
    func log(message: String) {
        print("core: \(message)")
    }
}

enum CoreStart {

    static func startOnce() {
        if HejtownikIos.shared.isStarted { return }
        #if DEBUG
        HejtownikIos.shared.start(logger: ConsoleCoreLogger())
        #else
        HejtownikIos.shared.start(logger: nil)
        #endif
    }
}
