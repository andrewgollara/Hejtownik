import SwiftUI

public extension View {

    func hejtoGlass(interactive: Bool = false, in shape: some Shape = Capsule()) -> some View {
        glassEffect(interactive ? Glass.regular.interactive(true) : Glass.regular, in: shape)
    }
}
