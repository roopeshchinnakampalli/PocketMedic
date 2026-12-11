import SwiftUI

enum Route: Hashable {
    case camera
    case chat(ChatSession.ID)
    case voice(ChatSession.ID?)
    case diagnostics
}

/// Shows the model setup until MedGemma is on the phone, then the app.
struct RootView: View {
    @EnvironmentObject var model: ModelService
    @StateObject private var store = ChatStore()
    @State private var path: [Route] = []

    var body: some View {
        Group {
            switch model.state {
            case .loaded:
                NavigationStack(path: $path) {
                    HomeView(path: $path)
                        .navigationDestination(for: Route.self) { route in
                            switch route {
                            case .camera:
                                CameraView(path: $path)
                            case .chat(let id):
                                if let session = store.session(id) { ChatView(session: session, path: $path) }
                            case .voice(let id):
                                VoiceView(session: id.flatMap { store.session($0) }, path: $path)
                            case .diagnostics:
                                SpikeView()
                            }
                        }
                }
                .environmentObject(store)
            default:
                SetupView()
            }
        }
        .tint(Theme.teal)
        // The design uses fixed light colors, so keep the app in light mode even when the phone is in dark mode.
        .preferredColorScheme(.light)
        .task { await model.loadIfNeeded() }
    }
}
