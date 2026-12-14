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
    @Environment(\.horizontalSizeClass) private var sizeClass

    var body: some View {
        Group {
            switch model.state {
            case .loaded:
                Group {
                    if sizeClass == .regular {
                        // Wide screens, such as iPhone Duo opened up: chats on the left, the open screen on the right.
                        NavigationSplitView {
                            HomeView(open: { path = [$0] })
                                .navigationSplitViewColumnWidth(min: 320, ideal: 380, max: 440)
                        } detail: {
                            NavigationStack(path: $path) {
                                DetailPlaceholder()
                                    .navigationDestination(for: Route.self, destination: destination)
                            }
                        }
                        .navigationSplitViewStyle(.balanced)
                    } else {
                        NavigationStack(path: $path) {
                            HomeView(open: { path.append($0) })
                                .navigationDestination(for: Route.self, destination: destination)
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

    @ViewBuilder
    private func destination(_ route: Route) -> some View {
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

/// Shown on the right of a wide screen before a chat is picked.
private struct DetailPlaceholder: View {
    var body: some View {
        VStack(spacing: 12) {
            Image(systemName: "cross.case").font(.system(size: 40, weight: .medium)).foregroundStyle(Theme.teal)
            Text("Pick a chat, or start a new check").font(.system(size: 17, weight: .semibold))
            Text("Everything is answered on this phone, offline.").font(.system(size: 14)).foregroundStyle(Theme.muted)
        }
        .foregroundStyle(Theme.ink)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(Theme.ground)
    }
}
