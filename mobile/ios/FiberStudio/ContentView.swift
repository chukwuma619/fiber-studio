import SwiftUI

struct ContentView: View {
    private let ffiVersion: String = {
        guard let ptr = fiber_version() else {
            return "unknown"
        }
        return String(cString: ptr)
    }()

    var body: some View {
        VStack(spacing: 12) {
            Text("Fiber Studio")
                .font(.title2.weight(.semibold))
            Text("fiber_version(): \(ffiVersion)")
                .font(.body.monospaced())
                .foregroundStyle(.secondary)
        }
        .padding()
    }
}

#Preview {
    ContentView()
}
